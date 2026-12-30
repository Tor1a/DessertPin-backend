package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StoreMenuService {

	private final StoreMenuRepository storeMenus;
	private final MenuRepository menus;
	private final Clock clock;
	private final ApplicationEventPublisher events;
	private final PublicPaths publicPaths;

	/** 운영자가 판매처를 내리거나(ADMIN) 다시 올린다. */
	@Transactional
	public StoreMenu setHidden(UUID storeMenuId, boolean hidden) {
		StoreMenu sm = storeMenus.findById(storeMenuId).orElseThrow(() -> new StoreMenuNotFoundException(storeMenuId));
		if (hidden) {
			sm.hideByAdmin(Instant.now(clock));
		} else {
			sm.unhideByAdmin();
		}
		Menu menu = menus.findById(sm.getMenuId()).orElseThrow();
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(List.of(menu))));
		return sm;
	}
}
