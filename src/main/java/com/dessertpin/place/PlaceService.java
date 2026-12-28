package com.dessertpin.place;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaNotFoundException;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuService;
import com.dessertpin.place.dto.AreaCount;
import com.dessertpin.place.dto.AreaMenuResponse;
import com.dessertpin.place.dto.AreaMenuResponse.AreaInfo;
import com.dessertpin.place.dto.AreaMenuResponse.MenuInfo;
import com.dessertpin.place.dto.AreaMenuResponse.Nearest;
import com.dessertpin.place.dto.AreaRef;
import com.dessertpin.place.dto.HomeResponse;
import com.dessertpin.place.dto.MenuPlacesResponse;
import com.dessertpin.place.dto.Offering;
import com.dessertpin.place.dto.PublicStore;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlaceService {

	private final AreaRepository areaRepository;
	private final MenuService menus;
	private final PlaceQueryRepository repository;
	private final Clock clock;

	public HomeResponse home() {
		Instant since = Instant.now(clock).minus(30, ChronoUnit.DAYS);
		return new HomeResponse(repository.findNewlyTrending(since), repository.findArrivals(since),
				repository.findTrendingMenus());
	}

	public MenuPlacesResponse menuPlaces(String menuSlug) {
		Menu menu = menus.findPublicBySlug(menuSlug).orElseThrow(() -> new MenuNotFoundException(menuSlug));
		List<OfferingRow> rows = repository.findPublicOfferings(menu.getId());
		Map<UUID, List<AreaRef>> areas = repository
				.findAreasOfStores(rows.stream().map(OfferingRow::storeId).distinct().toList());
		List<PublicStore> stores = toStores(rows, areas, null, null);
		return new MenuPlacesResponse(countByArea(stores), stores, repository.findChainNotes(menu.getId()));
	}

	public AreaMenuResponse areaMenu(String areaSlug, String menuSlug) {
		Area area = areaRepository.findBySlug(areaSlug).orElseThrow(() -> new AreaNotFoundException(areaSlug));
		Menu menu = menus.findPublicBySlug(menuSlug).orElseThrow(() -> new MenuNotFoundException(menuSlug));
		List<OfferingRow> rows = repository.findPublicOfferings(menu.getId());
		Map<UUID, List<AreaRef>> areas = repository
				.findAreasOfStores(rows.stream().map(OfferingRow::storeId).distinct().toList());
		List<PublicStore> byDistance = toStores(rows, areas, area.getCenterLat(), area.getCenterLng()).stream()
				.sorted(Comparator.comparing(PublicStore::distanceMeters)
						.thenComparing(PublicStore::name)
						.thenComparing(PublicStore::storeId))
				.toList();
		List<PublicStore> inArea = byDistance.stream()
				.filter(s -> s.areas().stream().anyMatch(a -> a.slug().equals(area.getSlug())))
				.toList();
		// 상권 안에 없으면 byDistance는 모두 상권 밖 매장이다.
		Nearest nearest = inArea.isEmpty() ? byDistance.stream().findFirst().map(PlaceService::toNearest).orElse(null)
				: null;
		return new AreaMenuResponse(
				new AreaInfo(area.getSlug(), area.getName(), area.getCenterLat(), area.getCenterLng()),
				new MenuInfo(menu.getSlug(), menu.getName(), menu.getStatus(), menu.getTrendingAt()), inArea,
				repository.findChainNotes(menu.getId()), nearest);
	}

	private static Nearest toNearest(PublicStore store) {
		return new Nearest(store.name(), store.areas().stream().findFirst().map(AreaRef::name).orElse(null));
	}

	/**
	 * 줄을 매장 단위로 묶는다. 최근 공개 순(같으면 이름순)이고, 매장 안에서는 기본 행이 먼저다.
	 * 중심 좌표가 없으면 distanceMeters는 null이다.
	 */
	static List<PublicStore> toStores(List<OfferingRow> rows, Map<UUID, List<AreaRef>> areas, Double centerLat,
			Double centerLng) {
		Map<UUID, List<OfferingRow>> byStore = rows.stream()
				.collect(Collectors.groupingBy(OfferingRow::storeId, LinkedHashMap::new, Collectors.toList()));
		return byStore.values().stream()
				.map(storeRows -> toStore(storeRows, areas, centerLat, centerLng))
				.sorted(Comparator.comparing(PublicStore::publishedAt).reversed()
						.thenComparing(PublicStore::name)
						.thenComparing(PublicStore::storeId))
				.toList();
	}

	private static PublicStore toStore(List<OfferingRow> rows, Map<UUID, List<AreaRef>> areas, Double centerLat,
			Double centerLng) {
		OfferingRow store = rows.getFirst();
		Integer distance = centerLat == null || centerLng == null ? null
				: (int) Math.round(Haversine.meters(centerLat, centerLng, store.lat(), store.lng()));
		List<Offering> offerings = rows.stream()
				.sorted(Comparator.comparing(OfferingRow::displayName, Comparator.nullsFirst(Comparator.naturalOrder())))
				.map(r -> new Offering(r.displayName(), r.price(), r.purchaseMode(), r.saleNote(), r.sourceUrl()))
				.toList();
		return new PublicStore(store.storeId(), store.storeName(), store.address(), store.lat(), store.lng(),
				store.instagramHandle(), store.orderUrl(), areas.getOrDefault(store.storeId(), List.of()),
				latest(rows, OfferingRow::lastVerifiedAt),
				rows.stream().map(OfferingRow::firstSeenOn).filter(Objects::nonNull)
						.min(Comparator.<LocalDate>naturalOrder()).orElse(null),
				latest(rows, OfferingRow::publishedAt), distance, offerings);
	}

	// 뷰가 lastVerifiedAt과 publishedAt이 NULL인 줄을 걸러 낸다.
	private static Instant latest(List<OfferingRow> rows, Function<OfferingRow, Instant> value) {
		return rows.stream().map(value).max(Comparator.naturalOrder()).orElseThrow();
	}

	/** 상권 이름순(같으면 slug순). 매장은 이미 하나씩이라 줄이 여러 개여도 한 번만 센다. */
	private static List<AreaCount> countByArea(List<PublicStore> stores) {
		return stores.stream()
				.flatMap(s -> s.areas().stream())
				.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
				.entrySet().stream()
				.map(e -> new AreaCount(e.getKey().slug(), e.getKey().name(), e.getValue().intValue()))
				.sorted(Comparator.comparing(AreaCount::name).thenComparing(AreaCount::slug))
				.toList();
	}
}
