package com.dessertpin.menu;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.dessertpin.menu.dto.UpdateMenuRequest;
import com.dessertpin.menu.dto.AdminMenuDetailResponse;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.signal.InsufficientSignalsException;
import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.MenuSignalRepository;
import com.dessertpin.signal.PromotionRule;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuService {

	private final MenuRepository repository;
	private final MenuTermRepository terms;
	private final MenuTermService termService;
	private final MenuSignalRepository signals;
	private final Clock clock;
	private final ApplicationEventPublisher events;

	@Transactional
	public Menu create(String name, String slug) {
		if (repository.existsByName(name)) {
			throw new DuplicateMenuException("이미 있는 메뉴 이름입니다: " + name);
		}
		if (repository.existsBySlug(slug)) {
			throw new DuplicateMenuException("이미 있는 slug입니다: " + slug);
		}
		String nameTerm = MenuTermService.normalize(name);
		terms.findByTermNormalizedAndRelation(nameTerm, TermRelation.ALIAS).ifPresent(existing -> {
			throw termService.conflict(existing.getMenuId(), null, nameTerm);
		});
		Menu menu;
		try {
			menu = repository.saveAndFlush(Menu.create(name, slug, Instant.now(clock)));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateMenuException("이미 있는 메뉴입니다: " + name + " / " + slug, e);
		}
		saveNameTerm(menu.getId(), nameTerm);
		return menu;
	}

	@Transactional
	public Menu update(Integer id, UpdateMenuRequest patch) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		String oldName = menu.getName();
		String oldSlug = menu.getSlug();
		boolean nameChanged = patch.name() != null && !patch.name().equals(oldName);
		boolean slugChanged = patch.slug() != null && !patch.slug().equals(oldSlug);
		if (!nameChanged && !slugChanged) {
			return menu;
		}
		if (nameChanged && repository.existsByName(patch.name())) {
			throw new DuplicateMenuException("이미 있는 메뉴 이름입니다: " + patch.name());
		}
		if (slugChanged && repository.existsBySlug(patch.slug())) {
			throw new DuplicateMenuException("이미 있는 slug입니다: " + patch.slug());
		}
		if (nameChanged) {
			String oldTerm = MenuTermService.normalize(oldName);
			String newTerm = MenuTermService.normalize(patch.name());
			if (!oldTerm.equals(newTerm)) {
				terms.findByTermNormalizedAndRelation(newTerm, TermRelation.ALIAS).ifPresent(existing -> {
					if (!existing.getMenuId().equals(id)) {
						throw termService.conflict(existing.getMenuId(), menu, newTerm);
					}
				});
				terms.deleteByMenuAndTerm(id, oldTerm, TermRelation.ALIAS);
				if (!terms.existsByMenuIdAndTermNormalizedAndRelation(id, newTerm, TermRelation.ALIAS)) {
					saveNameTerm(id, newTerm);
				}
			}
			menu.rename(patch.name());
		}
		if (slugChanged) {
			menu.changeSlug(patch.slug());
		}
		try {
			repository.flush();
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateMenuException("이미 있는 메뉴입니다.", e);
		}
		if (menu.getStatus().hasPublicPage()) {
			events.publishEvent(PublicContentChangedEvent.forMenuRenamed(oldSlug, menu.getSlug()));
		}
		return menu;
	}

	private void saveNameTerm(Integer menuId, String nameTerm) {
		try {
			terms.saveAndFlush(MenuTerm.of(menuId, nameTerm, TermRelation.ALIAS));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateTermException("이미 다른 메뉴의 표기입니다: " + nameTerm, e);
		}
	}

	@Transactional
	public Menu changeStatus(Integer id, MenuStatus next) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		if (menu.getStatus() == MenuStatus.CANDIDATE && next == MenuStatus.TRENDING) {
			List<MenuSignal> all = signals.findAllByMenuId(id);
			if (!PromotionRule.promotable(all)) {
				throw new InsufficientSignalsException(PromotionRule.qualifiedTypes(all));
			}
		}
		menu.changeStatus(next, Instant.now(clock));
		events.publishEvent(new PublicContentChangedEvent(List.of("/", "/menus/" + menu.getSlug())));
		return menu;
	}

	/** 메뉴, 표기, 신호를 쿼리 하나씩으로 읽는다. */
	public AdminMenuDetailResponse detail(Integer id) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		return AdminMenuDetailResponse.of(menu, terms.findAllByMenuIdOrderByIdAsc(id),
				signals.findAllByMenuIdOrderByObservedAtDescIdDesc(id));
	}

	public List<Menu> findAll() {
		return repository.findAllByOrderByIdDesc();
	}

	public List<Menu> findPublicListed() {
		return repository.findPublicListed();
	}

	public List<Menu> findPublicListed(MenuStatus status) {
		if (status == null) {
			return repository.findPublicListed();
		}
		if (!status.isPublicListed()) {
			throw new InvalidStatusFilterException(status.name());
		}
		return repository.findPublicListedByStatus(status);
	}

	public Optional<Menu> findPublicBySlug(String slug) {
		return repository.findBySlug(slug).filter(m -> m.getStatus().hasPublicPage());
	}
}
