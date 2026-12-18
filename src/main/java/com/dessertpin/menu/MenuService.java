package com.dessertpin.menu;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.dessertpin.revalidate.PublicContentChangedEvent;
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
		try {
			return repository.saveAndFlush(Menu.create(name, slug, Instant.now(clock)));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateMenuException("이미 있는 메뉴입니다: " + name + " / " + slug, e);
		}
	}

	@Transactional
	public Menu changeStatus(Integer id, MenuStatus next) {
		Menu menu = repository.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
		menu.changeStatus(next, Instant.now(clock));
		events.publishEvent(new PublicContentChangedEvent(List.of("/", "/menus/" + menu.getSlug())));
		return menu;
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
