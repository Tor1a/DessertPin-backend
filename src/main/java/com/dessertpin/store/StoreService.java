package com.dessertpin.store;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.area.UnknownAreaException;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import com.dessertpin.store.dto.CreateStoreRequest;
import com.dessertpin.store.dto.UpdateStoreRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StoreService {

	private final StoreRepository repository;
	private final AreaRepository areaRepository;
	private final MenuRepository menuRepository;
	private final ApplicationEventPublisher events;
	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final PublicPaths publicPaths;

	@Transactional
	public Store create(CreateStoreRequest request) {
		Set<Area> areas = resolveAreas(request.areaIds());
		return repository.save(Store.create(request.name(), request.address(), request.lat(), request.lng(),
				request.instagramHandle(), request.orderUrl(), areas));
	}

	@Transactional
	public Store update(UUID id, UpdateStoreRequest patch) {
		Store store = repository.findWithAreasById(id).orElseThrow(() -> new StoreNotFoundException(id));
		Set<String> areaSlugs = areaSlugs(store);
		boolean visibilityChanged = (patch.storeType() != null && patch.storeType() != store.getStoreType())
				|| (patch.status() != null && patch.status() != store.getStatus())
				|| (patch.published() != null && patch.published() != store.isPublished());
		boolean displayChanged = displayChanged(store, patch);
		if (patch.name() != null) {
			store.rename(patch.name());
		}
		if (patch.address() != null) {
			store.changeAddress(patch.address());
		}
		if (patch.lat() != null || patch.lng() != null) {
			store.moveTo(patch.lat() != null ? patch.lat() : store.getLat(),
					patch.lng() != null ? patch.lng() : store.getLng());
		}
		if (patch.instagramHandle() != null) {
			store.changeInstagramHandle(emptyToNull(patch.instagramHandle()));
		}
		if (patch.orderUrl() != null) {
			store.changeOrderUrl(emptyToNull(patch.orderUrl()));
		}
		if (patch.storeType() != null) {
			store.changeStoreType(patch.storeType());
		}
		if (patch.checkTier() != null) {
			store.changeCheckTier(patch.checkTier());
		}
		if (patch.status() != null) {
			store.changeStatus(patch.status());
		}
		if (patch.published() != null) {
			store.changePublished(patch.published(), Instant.now(clock));
		}
		if (patch.areaIds() != null) {
			store.replaceAreas(resolveAreas(patch.areaIds()));
		}
		if (visibilityChanged || displayChanged) {
			// 상권이 바뀌었으면 빠져나간 상권의 페이지도 재생성한다.
			areaSlugs.addAll(areaSlugs(store));
			requestRevalidation(store, areaSlugs);
		}
		return store;
	}

	/** 공개 화면에 나오는 값(이름, 주소, 좌표, 인스타, 예약·주문 링크, 상권)을 실제로 다른 값으로 바꾸는지. */
	private static boolean displayChanged(Store store, UpdateStoreRequest patch) {
		return (patch.name() != null && !patch.name().equals(store.getName()))
				|| (patch.address() != null && !patch.address().equals(store.getAddress()))
				|| (patch.lat() != null && patch.lat() != store.getLat())
				|| (patch.lng() != null && patch.lng() != store.getLng())
				|| (patch.instagramHandle() != null
						&& !Objects.equals(emptyToNull(patch.instagramHandle()), store.getInstagramHandle()))
				|| (patch.orderUrl() != null
						&& !Objects.equals(emptyToNull(patch.orderUrl()), store.getOrderUrl()))
				|| (patch.areaIds() != null && !new HashSet<>(patch.areaIds()).equals(areaIds(store)));
	}

	private static String emptyToNull(String value) {
		return value.isEmpty() ? null : value;
	}

	private static Set<Integer> areaIds(Store store) {
		return store.getAreas().stream().map(Area::getId).collect(Collectors.toSet());
	}

	private static Set<String> areaSlugs(Store store) {
		return store.getAreas().stream().map(Area::getSlug).collect(Collectors.toCollection(TreeSet::new));
	}

	/** 한 번도 공개한 적 없는 매장만 지운다. 딸린 기록을 자식 행부터 지우고, 공개 메뉴를 팔던 매장이면 재생성을 요청한다. */
	@Transactional
	public void delete(UUID id) {
		Store store = repository.findById(id).orElseThrow(() -> new StoreNotFoundException(id));
		if (store.isPublished() || store.isEverPublished()) {
			throw new StoreNotDeletableException();
		}
		List<Menu> sold = menuRepository.findAllSoldByStore(id);
		// 판매 관계와 상권을 지우기 전에 경로를 계산한다.
		List<String> paths = sold.isEmpty() ? List.of() : publicPaths.forMenus(sold);
		jdbc.update("delete from reports where store_id = ? or store_menu_id in (select id from store_menus where store_id = ?)",
				id, id);
		jdbc.update("delete from menu_checks where store_id = ?", id);
		jdbc.update("delete from store_menus where store_id = ?", id);
		jdbc.update("delete from store_areas where store_id = ?", id);
		// 확인 뒤 공개되었으면 0건이 지워지고, 예외로 위의 삭제까지 되돌린다.
		if (jdbc.update("delete from stores where id = ? and not is_published and first_published_at is null", id) == 0) {
			throw new StoreNotDeletableException();
		}
		if (sold.stream().anyMatch(m -> m.getStatus().hasPublicPage())) {
			events.publishEvent(new PublicContentChangedEvent(paths));
		}
	}

	/** 공개 화면에 영향을 주는 변경이면, 이 매장이 나오던 메뉴 페이지·상권 × 메뉴 페이지와 홈의 재생성을 요청한다. */
	private void requestRevalidation(Store store, Set<String> areaSlugs) {
		List<Menu> sold = menuRepository.findAllSoldByStore(store.getId());
		if (sold.isEmpty()) {
			return;
		}
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(sold, areaSlugs)));
	}

	public List<Store> findAll() {
		return repository.findAllByOrderByCreatedAtDescIdDesc();
	}

	private Set<Area> resolveAreas(List<Integer> areaIds) {
		if (areaIds == null || areaIds.isEmpty()) {
			return Set.of();
		}
		Set<Integer> wanted = new HashSet<>(areaIds);
		List<Area> found = areaRepository.findAllById(wanted);
		if (found.size() != wanted.size()) {
			throw new UnknownAreaException("없는 상권이 포함되어 있습니다: " + areaIds);
		}
		return new HashSet<>(found);
	}
}
