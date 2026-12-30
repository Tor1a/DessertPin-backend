package com.dessertpin.place;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaNotFoundException;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.place.dto.AreaCount;
import com.dessertpin.place.dto.AreaMenuResponse;
import com.dessertpin.place.dto.PublicArea;
import com.dessertpin.place.dto.AreaMenuResponse.AreaInfo;
import com.dessertpin.place.dto.AreaMenuResponse.MenuInfo;
import com.dessertpin.place.dto.AreaMenuResponse.Nearest;
import com.dessertpin.place.dto.AreaRef;
import com.dessertpin.place.dto.HomeResponse;
import com.dessertpin.place.dto.HomeResponse.MenuRef;
import com.dessertpin.place.dto.MenuPlacesResponse;
import com.dessertpin.place.dto.Offering;
import com.dessertpin.place.dto.PublicStore;
import com.dessertpin.place.dto.StoreRef;
import com.dessertpin.place.dto.UpdatesResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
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
				repository.findTrendingMenus(), repository.findTrendingWithStores());
	}

	/** areas와 menus는 쉼표로 구분한 slug 목록이다. since는 90일 전부터 지금까지로 자른다. */
	public UpdatesResponse updates(String areas, String menuList, Instant since) {
		List<String> areaSlugs = slugs(areas, 5);
		List<String> menuSlugs = slugs(menuList, 20);
		if (areaSlugs.isEmpty()) {
			throw new InvalidUpdatesRequestException();
		}
		List<AreaRef> publicAreas = areaSlugs.stream()
				.flatMap(slug -> areaRepository.findBySlug(slug).stream())
				.map(a -> new AreaRef(a.getSlug(), a.getName()))
				.toList();
		List<MenuRef> publicMenus = menuSlugs.stream()
				.flatMap(slug -> menus.findPublicBySlug(slug).stream())
				.map(m -> new MenuRef(m.getSlug(), m.getName()))
				.toList();
		Instant from = since == null ? null : clamp(since);
		// 요청한 메뉴가 모두 내려갔으면 "모든 메뉴"로 넓히지 않는다.
		if (from == null || publicAreas.isEmpty() || (!menuSlugs.isEmpty() && publicMenus.isEmpty())) {
			return new UpdatesResponse(publicAreas, publicMenus, from, List.of(), 0);
		}
		var found = repository.findUpdates(publicAreas.stream().map(AreaRef::slug).toList(),
				publicMenus.stream().map(MenuRef::slug).toList(), from);
		return new UpdatesResponse(publicAreas, publicMenus, from, found.items(), found.total());
	}

	private Instant clamp(Instant since) {
		Instant now = Instant.now(clock);
		Instant oldest = now.minus(90, ChronoUnit.DAYS);
		if (since.isBefore(oldest)) {
			return oldest;
		}
		return since.isAfter(now) ? now : since;
	}

	/** 공백을 없애고 빈 값과 중복을 뺀다. 개수가 max를 넘거나 100자를 넘는 값이 있으면 400. */
	private static List<String> slugs(String value, int max) {
		if (value == null) {
			return List.of();
		}
		List<String> slugs = Arrays.stream(value.split(","))
				.map(String::strip)
				.filter(s -> !s.isEmpty())
				.distinct()
				.toList();
		if (slugs.size() > max || slugs.stream().anyMatch(s -> s.length() > 100)) {
			throw new InvalidUpdatesRequestException();
		}
		return slugs;
	}

	public List<PublicArea> areas() {
		return repository.findAreas();
	}

	public List<StoreRef> areaStores(String areaSlug) {
		Area area = areaRepository.findBySlug(areaSlug).orElseThrow(() -> new AreaNotFoundException(areaSlug));
		return repository.findPublicStores(area.getId());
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
		// 상권 안에 매장이 없으므로 현재 상권은 목록에 들어가지 않는다.
		List<AreaCount> otherAreas = inArea.isEmpty() && menu.getStatus() != MenuStatus.ARCHIVED
				? nearestAreas(area, byDistance)
				: List.of();
		return new AreaMenuResponse(
				new AreaInfo(area.getSlug(), area.getName(), area.getCenterLat(), area.getCenterLng()),
				new MenuInfo(menu.getSlug(), menu.getName(), menu.getStatus(), menu.getTrendingAt()), inArea,
				repository.findChainNotes(menu.getId()), nearest, otherAreas);
	}

	/** 상권 중심이 가까운 순(같으면 이름순, slug순)으로 5개까지. */
	private List<AreaCount> nearestAreas(Area from, List<PublicStore> stores) {
		Map<String, Double> meters = areaRepository.findAll().stream()
				.collect(Collectors.toMap(Area::getSlug, a -> Haversine.meters(from.getCenterLat(), from.getCenterLng(),
						a.getCenterLat(), a.getCenterLng())));
		return countByArea(stores).stream()
				.sorted(Comparator.comparing((AreaCount c) -> meters.get(c.slug()))
						.thenComparing(AreaCount::name)
						.thenComparing(AreaCount::slug))
				.limit(5)
				.toList();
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
		Map<AreaRef, List<PublicStore>> byArea = new HashMap<>();
		stores.forEach(s -> s.areas().forEach(a -> byArea.computeIfAbsent(a, k -> new ArrayList<>()).add(s)));
		return byArea.entrySet().stream()
				.map(e -> new AreaCount(e.getKey().slug(), e.getKey().name(), e.getValue().size(),
						e.getValue().stream().map(PublicStore::firstSeenOn).filter(Objects::nonNull)
								.max(Comparator.<LocalDate>naturalOrder()).orElse(null)))
				.sorted(Comparator.comparing(AreaCount::name).thenComparing(AreaCount::slug))
				.toList();
	}
}
