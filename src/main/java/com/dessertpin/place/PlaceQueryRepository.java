package com.dessertpin.place;

import com.dessertpin.menu.chain.ChainMatchType;
import com.dessertpin.place.dto.AreaRef;
import com.dessertpin.place.dto.ChainNote;
import com.dessertpin.place.dto.HomeResponse.AreaArrivals;
import com.dessertpin.place.dto.HomeResponse.AreaStoreCount;
import com.dessertpin.place.dto.HomeResponse.ArrivalEntry;
import com.dessertpin.place.dto.HomeResponse.MenuRef;
import com.dessertpin.place.dto.HomeResponse.NewlyTrending;
import com.dessertpin.place.dto.HomeResponse.RegionStores;
import com.dessertpin.place.dto.HomeResponse.TrendingMenu;
import com.dessertpin.place.dto.PublicArea;
import com.dessertpin.place.dto.StoreRef;
import com.dessertpin.place.dto.UpdatesResponse.UpdateItem;
import com.dessertpin.survey.PurchaseMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// 공개 대상은 public_store_menus 뷰에서만 고른다. 뷰에 없는 열만 원본 테이블에서 가져온다.
// DB 기본 정렬(en_US)은 한글을 가나다순으로 놓지 않아 이름은 "C" 정렬(코드값 순)을 쓴다.
@Repository
@RequiredArgsConstructor
public class PlaceQueryRepository {

	// 매장 × 메뉴의 최초 공개 시각. 홈 "새로 들어온 디저트"와 새 판매처 조회가 함께 쓴다. 뒤에 ")"를 이어 닫는다.
	private static final String FIRSTS_CTE = """
			-- 공개 대상은 뷰에서 고르고, 날짜는 보존한 최초 시각 중 가장 늦은 값
			with firsts as (
			  select sm.store_id, sm.menu_id,
			         greatest(min(coalesce(sm.first_published_at, sm.published_at)),
			                  max(s.first_published_at), max(m.first_published_at)) as first_pub
			  from store_menus sm
			  join stores s on s.id = sm.store_id
			  join menus m on m.id = sm.menu_id
			  where exists (select 1 from public_store_menus v
			                where v.store_id = sm.store_id and v.menu_id = sm.menu_id)
			  group by sm.store_id, sm.menu_id
			""";

	private final JdbcTemplate jdbc;

	List<OfferingRow> findPublicOfferings(int menuId) {
		return jdbc.query("""
				select v.store_id, s.name, s.address, s.lat, s.lng, s.instagram_handle, s.order_url,
				       sm.display_name, sm.price, v.purchase_mode, v.sale_note, v.source_url,
				       v.first_seen_on, v.last_verified_at, v.published_at
				from public_store_menus v
				join store_menus sm on sm.id = v.store_menu_id
				join stores s on s.id = v.store_id
				where v.menu_id = ?
				""", (rs, i) -> new OfferingRow(rs.getObject("store_id", UUID.class), rs.getString("name"),
				rs.getString("address"), rs.getDouble("lat"), rs.getDouble("lng"), rs.getString("instagram_handle"),
				rs.getString("order_url"),
				rs.getString("display_name"), rs.getObject("price", Integer.class),
				PurchaseMode.valueOf(rs.getString("purchase_mode")), rs.getString("sale_note"),
				rs.getString("source_url"), rs.getObject("first_seen_on", LocalDate.class),
				instant(rs, "last_verified_at"), instant(rs, "published_at")), menuId);
	}

	/** 매장이 이 메뉴를 공개 판매 중인지. 공개 판매처 목록과 같은 뷰에서 본다. */
	public boolean sellsPublicly(int menuId, UUID storeId) {
		return jdbc.queryForObject("""
				select exists (select 1 from public_store_menus where menu_id = ? and store_id = ?)
				""", Boolean.class, menuId, storeId);
	}

	/** 공개 중인 개인 매장이나 체인 지점이고 영업 중인지. 파는 메뉴는 보지 않는다. */
	public boolean isPublicStore(UUID storeId) {
		return jdbc.queryForObject("""
				select exists (select 1 from stores
				where id = ? and is_published and status = 'ACTIVE' and store_type in ('INDEPENDENT', 'CHAIN'))
				""", Boolean.class, storeId);
	}

	/** 상권의 공개 매장. 조건은 isPublicStore와 같다. 이름순, 같으면 id순. */
	List<StoreRef> findPublicStores(int areaId) {
		return jdbc.query("""
				select s.id, s.name from stores s
				join store_areas sa on sa.store_id = s.id
				where sa.area_id = ? and s.is_published and s.status = 'ACTIVE' and s.store_type in ('INDEPENDENT', 'CHAIN')
				order by s.name collate "C", s.id
				""", (rs, i) -> new StoreRef(rs.getObject("id", UUID.class), rs.getString("name")), areaId);
	}

	/** 상권 안의 공개 판매처 수. 공개 상권 화면과 같은 뷰에서 센다. */
	public int countPublicStores(int menuId, int areaId) {
		return jdbc.queryForObject("""
				select count(distinct v.store_id)
				from public_store_menus v
				join store_areas sa on sa.store_id = v.store_id
				where v.menu_id = ? and sa.area_id = ?
				""", Integer.class, menuId, areaId);
	}

	/** 모든 상권. 이름순, 같으면 slug순. */
	/**
	 * 모든 상권. 이름순, 같으면 slug순. 지역은 상권에 속한 매장 주소에서 가장 많이 나온 지역이고,
	 * 같으면 지역 이름순으로 앞선 것, 매장이 없으면 기타다.
	 */
	List<PublicArea> findAreas() {
		Map<String, Map<String, Integer>> counts = new HashMap<>();
		jdbc.query("""
				select a.slug, s.address
				from store_areas sa
				join areas a on a.id = sa.area_id
				join stores s on s.id = sa.store_id
				""", rs -> {
			counts.computeIfAbsent(rs.getString("slug"), k -> new HashMap<>())
					.merge(Regions.of(rs.getString("address")), 1, Integer::sum);
		});
		return jdbc.query("select slug, name from areas order by name collate \"C\", slug", (rs, i) -> {
			String slug = rs.getString("slug");
			String region = counts.getOrDefault(slug, Map.of()).entrySet().stream()
					.min(Map.Entry.<String, Integer>comparingByValue().reversed()
							.thenComparing(Map.Entry.comparingByKey()))
					.map(Map.Entry::getKey).orElse(Regions.UNKNOWN);
			return new PublicArea(slug, rs.getString("name"), region);
		});
	}

	/** 매장별 상권. 상권 이름순, 같으면 slug순. 상권이 없는 매장은 맵에 없다. */
	public Map<UUID, List<AreaRef>> findAreasOfStores(Collection<UUID> storeIds) {
		Map<UUID, List<AreaRef>> areas = new HashMap<>();
		if (storeIds.isEmpty()) {
			return areas;
		}
		jdbc.query("""
				select sa.store_id, a.slug, a.name
				from store_areas sa
				join areas a on a.id = sa.area_id
				where sa.store_id in (%s)
				order by a.name collate "C", a.slug
				""".formatted(placeholders(storeIds.size())), rs -> {
			areas.computeIfAbsent(rs.getObject("store_id", UUID.class), id -> new ArrayList<>())
					.add(new AreaRef(rs.getString("slug"), rs.getString("name")));
		}, storeIds.toArray());
		return areas;
	}

	public List<ChainNote> findChainNotes(int menuId) {
		return jdbc.query("""
				select brand_name, source_url, checked_on, product_name, match_type
				from menu_chain_notes
				where menu_id = ?
				order by checked_on desc, brand_name collate "C"
				""", (rs, i) -> new ChainNote(rs.getString("brand_name"), rs.getString("source_url"),
				rs.getObject("checked_on", LocalDate.class), rs.getString("product_name"),
				ChainMatchType.valueOf(rs.getString("match_type"))), menuId);
	}

	/** since 이후에 유행이 시작된 TRENDING 메뉴를 최신순으로 10개까지. */
	List<NewlyTrending> findNewlyTrending(Instant since) {
		return jdbc.query("""
				select slug, name, trending_at
				from menus
				where status = 'TRENDING' and trending_at >= ?
				order by trending_at desc, name collate "C"
				limit 10
				""", (rs, i) -> new NewlyTrending(rs.getString("slug"), rs.getString("name"),
				instant(rs, "trending_at")), since.atOffset(ZoneOffset.UTC));
	}

	/**
	 * 유행 메뉴를 공개 판매 매장이 많은 순(같으면 유행 시작 최신순, 이름순)으로 준다.
	 * 매장은 주소로 지역을 나누고, 지역마다 판매 상권 전부와 상권 없는 매장 수를 붙인다.
	 */
	List<TrendingMenu> findTrendingWithStores() {
		// 메뉴 → 지역 → (상권 → 매장들), 상권 없는 매장은 상권 키 null로 모은다.
		Map<Integer, Map<String, Map<AreaRef, Set<UUID>>>> byMenu = new HashMap<>();
		jdbc.query("""
				select distinct v.menu_id, v.store_id, s.address, a.slug, a.name
				from public_store_menus v
				join stores s on s.id = v.store_id
				left join store_areas sa on sa.store_id = v.store_id
				left join areas a on a.id = sa.area_id
				""", rs -> {
			String slug = rs.getString("slug");
			AreaRef area = slug == null ? NO_AREA : new AreaRef(slug, rs.getString("name"));
			byMenu.computeIfAbsent(rs.getInt("menu_id"), id -> new HashMap<>())
					.computeIfAbsent(Regions.of(rs.getString("address")), r -> new HashMap<>())
					.computeIfAbsent(area, a -> new HashSet<>())
					.add(rs.getObject("store_id", UUID.class));
		});
		List<TrendingMenu> menus = jdbc.query("""
				select m.id, m.slug, m.name, m.trending_at
				from menus m
				where m.status = 'TRENDING'
				""", (rs, i) -> {
			List<RegionStores> regions = regionsOf(byMenu.getOrDefault(rs.getInt("id"), Map.of()));
			int storeCount = regions.stream().mapToInt(RegionStores::storeCount).sum();
			return new TrendingMenu(rs.getString("slug"), rs.getString("name"), instant(rs, "trending_at"),
					storeCount, regions);
		});
		return menus.stream()
				.sorted(Comparator.comparingInt(TrendingMenu::storeCount).reversed()
						.thenComparing(TrendingMenu::trendingAt, Comparator.reverseOrder())
						.thenComparing(TrendingMenu::name, KOREAN))
				.toList();
	}

	private static final AreaRef NO_AREA = new AreaRef("", "");

	// DB의 collate "C"와 같이 코드 포인트 순으로 비교한다.
	private static final Comparator<String> KOREAN = Comparator.naturalOrder();

	private static List<RegionStores> regionsOf(Map<String, Map<AreaRef, Set<UUID>>> regions) {
		List<RegionStores> result = new ArrayList<>();
		regions.forEach((region, areas) -> {
			Set<UUID> all = new HashSet<>();
			areas.values().forEach(all::addAll);
			int others = areas.getOrDefault(NO_AREA, Set.of()).size();
			List<AreaStoreCount> counts = areas.entrySet().stream()
					.filter(e -> !NO_AREA.equals(e.getKey()))
					.map(e -> new AreaStoreCount(e.getKey().slug(), e.getKey().name(), e.getValue().size()))
					.sorted(Comparator.comparingInt(AreaStoreCount::storeCount).reversed()
							.thenComparing(AreaStoreCount::name, KOREAN)
							.thenComparing(AreaStoreCount::slug))
					.toList();
			result.add(new RegionStores(region, all.size(), others, counts));
		});
		result.sort(Comparator.comparingInt(RegionStores::storeCount).reversed()
				.thenComparing(RegionStores::name, KOREAN));
		return List.copyOf(result);
	}

	List<MenuRef> findTrendingMenus() {
		return jdbc.query("select slug, name from menus where status = 'TRENDING' order by name collate \"C\"",
				(rs, i) -> new MenuRef(rs.getString("slug"), rs.getString("name")));
	}

	/**
	 * 매장 × 메뉴의 최초 공개 시각이 since 이후인 것만 상권 · 한국 날짜 · 메뉴로 묶는다.
	 * 상권은 이름순(같으면 slug순), 상권마다 최신 날짜 · 메뉴 이름순으로 20줄까지.
	 */
	List<AreaArrivals> findArrivals(Instant since) {
		Map<String, AreaArrivals> areas = new LinkedHashMap<>();
		jdbc.query(FIRSTS_CTE + """
				), lines as (
				  select a.slug, a.name as area_name, (f.first_pub at time zone 'Asia/Seoul')::date as day,
				         m.slug as menu_slug, m.name as menu_name, count(distinct f.store_id) as store_count
				  from firsts f
				  join store_areas sa on sa.store_id = f.store_id
				  join areas a on a.id = sa.area_id
				  join menus m on m.id = f.menu_id
				  where f.first_pub >= ?
				  group by a.slug, a.name, day, m.slug, m.name
				)
				select * from (
				  select l.*, row_number() over (partition by l.slug order by l.day desc, l.menu_name collate "C") as rn
				  from lines l
				) x
				where rn <= 20
				order by area_name collate "C", slug, day desc, menu_name collate "C"
				""", rs -> {
			String slug = rs.getString("slug");
			String name = rs.getString("area_name");
			areas.computeIfAbsent(slug, s -> new AreaArrivals(s, name, new ArrayList<>()))
					.entries()
					.add(new ArrivalEntry(rs.getObject("day", LocalDate.class), rs.getString("menu_slug"),
							rs.getString("menu_name"), rs.getInt("store_count")));
		}, since.atOffset(ZoneOffset.UTC));
		return List.copyOf(areas.values());
	}

	/**
	 * 최초 공개 시각이 since 이후인 매장 × 메뉴를 상권 × 메뉴로 묶는다. 최신순(같으면 상권·메뉴 이름순) 20줄까지.
	 * total은 줄 제한과 무관한 서로 다른 매장 × 메뉴 수다. menuSlugs가 비면 모든 메뉴를 본다.
	 */
	Updates findUpdates(List<String> areaSlugs, List<String> menuSlugs, Instant since) {
		String menuFilter = menuSlugs.isEmpty() ? "" : "and m.slug in (%s)".formatted(placeholders(menuSlugs.size()));
		List<Object> args = new ArrayList<>();
		args.add(since.atOffset(ZoneOffset.UTC));
		args.addAll(areaSlugs);
		args.addAll(menuSlugs);
		List<UpdateItem> items = new ArrayList<>();
		int[] total = {0};
		jdbc.query(FIRSTS_CTE + """
				), hits as (
				  select f.store_id, f.menu_id, f.first_pub, a.slug as area_slug, a.name as area_name,
				         m.slug as menu_slug, m.name as menu_name
				  from firsts f
				  join store_areas sa on sa.store_id = f.store_id
				  join areas a on a.id = sa.area_id
				  join menus m on m.id = f.menu_id
				  where f.first_pub >= ? and a.slug in (%s) %s
				)
				select area_slug, area_name, menu_slug, menu_name, count(distinct store_id) as store_count,
				       max(first_pub) as latest_at,
				       (select count(distinct (store_id, menu_id)) from hits) as total
				from hits
				group by area_slug, area_name, menu_slug, menu_name
				order by latest_at desc, area_name collate "C", area_slug, menu_name collate "C"
				limit 20
				""".formatted(placeholders(areaSlugs.size()), menuFilter), rs -> {
			total[0] = rs.getInt("total");
			items.add(new UpdateItem(rs.getString("area_slug"), rs.getString("area_name"), rs.getString("menu_slug"),
					rs.getString("menu_name"), rs.getInt("store_count"), instant(rs, "latest_at")));
		}, args.toArray());
		return new Updates(items, total[0]);
	}

	record Updates(List<UpdateItem> items, int total) {
	}

	private static String placeholders(int count) {
		return String.join(",", Collections.nCopies(count, "?"));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		return rs.getObject(column, OffsetDateTime.class).toInstant();
	}
}
