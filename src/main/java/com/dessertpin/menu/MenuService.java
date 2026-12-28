package com.dessertpin.menu;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.dessertpin.menu.chain.ChainNoteService;
import com.dessertpin.menu.dto.UpdateMenuRequest;
import com.dessertpin.menu.dto.AdminMenuDetailResponse;
import com.dessertpin.menu.dto.MenuOrigins;
import com.dessertpin.menu.dto.PublicStatusChange;
import com.dessertpin.menu.photo.MenuPhotoService;
import com.dessertpin.menu.photo.MenuPhotoStore;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import com.dessertpin.signal.InsufficientSignalsException;
import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.MenuSignalRepository;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.signal.SignalProgress;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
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
	private final MenuStatusChangeRepository statusChanges;
	private final Clock clock;
	private final ApplicationEventPublisher events;
	private final JdbcTemplate jdbc;
	private final PublicPaths publicPaths;
	private final MenuPhotoStore photos;
	private final ChainNoteService chainNotes;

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
		boolean introChanged = menu.changeIntro(patch.description(), patch.ingredients(), patch.textures());
		if (!nameChanged && !slugChanged && !introChanged) {
			return menu;
		}
		try {
			repository.flush();
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateMenuException("이미 있는 메뉴입니다.", e);
		}
		if (menu.getStatus().hasPublicPage()) {
			List<String> paths = nameChanged || slugChanged
					? publicPaths.forMenuRenamed(menu, oldSlug)
					: publicPaths.forMenus(List.of(menu));
			events.publishEvent(new PublicContentChangedEvent(paths));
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
	public Menu changeStatus(Integer id, MenuStatus next, String publicReason) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		Instant now = Instant.now(clock);
		if (menu.getStatus() == MenuStatus.CANDIDATE && next == MenuStatus.TRENDING) {
			List<MenuSignal> all = signals.findAllByMenuId(id);
			PromotionRule.Evaluation evaluation = PromotionRule.evaluate(all, now);
			if (!evaluation.promotable()) {
				throw new InsufficientSignalsException(evaluation.qualifiedTypes());
			}
		}
		MenuStatus previous = menu.getStatus();
		menu.changeStatus(next, now);
		statusChanges.save(MenuStatusChange.of(id, previous, next, publicReason, now));
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(List.of(menu))));
		return menu;
	}

	/** 현재 단계의 공개 사유를 고친다. 현재 단계의 기록이 없으면 단계를 바꾼 시각으로 만든다. */
	@Transactional
	public Menu changeStatusReason(Integer id, String publicReason) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		if (menu.getStatus() == MenuStatus.CANDIDATE) {
			throw new CandidateStatusReasonException();
		}
		Optional<MenuStatusChange> current = currentStatusChange(menu);
		if (Objects.equals(current.map(MenuStatusChange::getPublicReason).orElse(null), publicReason)) {
			return menu;
		}
		current.ifPresentOrElse(change -> change.changePublicReason(publicReason),
				() -> statusChanges.save(MenuStatusChange.of(id, menu.getStatus(), menu.getStatus(), publicReason,
						menu.getStatusChangedAt())));
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(List.of(menu))));
		return menu;
	}

	/** 가장 최근 기록이 현재 단계의 것일 때만 그 사유. 예전 단계의 사유는 따라붙지 않는다. */
	public Optional<String> currentStatusReason(Menu menu) {
		return currentStatusChange(menu).map(MenuStatusChange::getPublicReason);
	}

	/** 최근 것부터 최대 20건. 후보 단계로의 기록은 공개하지 않는다. */
	public List<PublicStatusChange> publicStatusHistory(Menu menu) {
		return statusChanges.findTop20ByMenuIdOrderByChangedAtDescIdDesc(menu.getId()).stream()
				.filter(change -> change.getToStatus() != MenuStatus.CANDIDATE)
				.map(PublicStatusChange::from)
				.toList();
	}

	private Optional<MenuStatusChange> currentStatusChange(Menu menu) {
		return statusChanges.findFirstByMenuIdOrderByChangedAtDescIdDesc(menu.getId())
				.filter(change -> change.getToStatus() == menu.getStatus());
	}

	/** 후보 메뉴만 지운다. 딸린 기록을 자식 행부터 지운다(표기는 FK cascade). */
	@Transactional
	public void delete(Integer id) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		if (menu.getStatus() != MenuStatus.CANDIDATE) {
			throw new MenuNotDeletableException();
		}
		jdbc.update("delete from reports where store_menu_id in (select id from store_menus where menu_id = ?)", id);
		jdbc.update("delete from menu_checks where menu_id = ?", id);
		jdbc.update("delete from store_menus where menu_id = ?", id);
		jdbc.update("delete from menu_signals where menu_id = ?", id);
		jdbc.update("delete from menu_chain_notes where menu_id = ?", id);
		jdbc.update("update search_events set menu_id = null where menu_id = ?", id);
		jdbc.update("delete from arrival_alerts where menu_id = ?", id);
		// 확인 뒤 상태가 바뀌었으면 0건이 지워지고, 예외로 위의 삭제까지 되돌린다.
		if (jdbc.update("delete from menus where id = ? and status = 'CANDIDATE'", id) == 0) {
			throw new MenuNotDeletableException();
		}
	}

	/** 메뉴, 표기, 신호, 현재 단계의 사유, 사진 정보(바이트 제외), 체인 판매 정보, 발견 경로를 쿼리 하나씩으로 읽는다. */
	public AdminMenuDetailResponse detail(Integer id) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		return AdminMenuDetailResponse.of(menu, terms.findAllByMenuIdOrderByIdAsc(id),
				signals.findAllByMenuIdOrderByObservedAtDescIdDesc(id), currentStatusReason(menu).orElse(null),
				currentPhoto(menu).orElse(null),
				chainNotes.list(id), origins(id), Instant.now(clock));
	}

	private MenuOrigins origins(Integer menuId) {
		List<MenuOrigins.Search> searches = jdbc.query("""
				select query_normalized, action, decided_at, searches_at_decision
				from search_query_decisions
				where menu_id = ?
				order by decided_at, query_normalized
				""", (rs, i) -> new MenuOrigins.Search(rs.getString("query_normalized"), rs.getString("action"),
				rs.getObject("decided_at", OffsetDateTime.class).toInstant(), rs.getInt("searches_at_decision")),
				menuId);
		List<MenuOrigins.Discovery> discoveries = jdbc.query("""
				select t.term, t.decision, t.first_seen_date, coalesce(sum(d.post_count), 0) as post_count
				from discovery_terms t
				left join discovery_term_daily d on d.term_id = t.id
				where t.menu_id = ?
				group by t.id
				order by t.first_seen_date, t.term
				""", (rs, i) -> new MenuOrigins.Discovery(rs.getString("term"), rs.getString("decision"),
				rs.getObject("first_seen_date", LocalDate.class), rs.getInt("post_count")),
				menuId);
		return new MenuOrigins(searches, discoveries);
	}

	/** 후보 메뉴의 근거 현황(메뉴 id별). 후보가 아닌 메뉴는 담지 않는다. 신호는 한 번에 읽는다. */
	public Map<Integer, SignalProgress> candidateProgress(List<Menu> menus) {
		List<Integer> ids = menus.stream()
				.filter(m -> m.getStatus() == MenuStatus.CANDIDATE)
				.map(Menu::getId)
				.toList();
		Map<Integer, List<MenuSignal>> byMenu = signals.findAllByMenuIdIn(ids).stream()
				.collect(Collectors.groupingBy(MenuSignal::getMenuId));
		Instant now = Instant.now(clock);
		return ids.stream().collect(Collectors.toMap(Function.identity(),
				id -> SignalProgress.of(PromotionRule.evaluate(byMenu.getOrDefault(id, List.of()), now))));
	}

	/** 사진 바이트는 읽지 않고 주소와 출처만 만든다. */
	public Optional<MenuPhotoService.PhotoView> currentPhoto(Menu menu) {
		return photos.findMeta(menu.getId())
				.map(p -> new MenuPhotoService.PhotoView(MenuPhotoService.publicUrl(menu.getSlug(), p.sha256()),
						p.credit()));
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
