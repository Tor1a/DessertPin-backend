package com.dessertpin.support;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// 공개 조회 테스트가 공유하는 데이터 준비 도구. public_store_menus에 나오는 행을 SQL로 직접 넣는다.
public final class PublicFixtures {

	private PublicFixtures() {
	}

	public static int area(JdbcTemplate jdbc, String slug, String name, double lat, double lng) {
		return jdbc.queryForObject("""
			insert into areas(slug, name, center_lat, center_lng) values (?, ?, ?, ?) returning id
			""", Integer.class, slug, name, lat, lng);
	}

	public static int menu(JdbcTemplate jdbc, String slug, String name, String status) {
		return jdbc.queryForObject("""
			insert into menus(slug, name, status, trending_at, first_published_at)
			values (?, ?, ?, case when ? = 'TRENDING' then now() end,
			  case when ? <> 'CANDIDATE' then now() - interval '365 days' end) returning id
			""", Integer.class, slug, name, status, status, status);
	}

	public static UUID publicStore(JdbcTemplate jdbc, String name, double lat, double lng, int... areaIds) {
		UUID storeId = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published, first_published_at)
			values (?, ?, ?, ?, 'INDEPENDENT', 'ACTIVE', true, now() - interval '365 days') returning id
			""", UUID.class, name, "서울 " + name, lat, lng);
		for (int areaId : areaIds) {
			jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", storeId, areaId);
		}
		return storeId;
	}

	/** publishedAgo는 PostgreSQL interval 표기다(예: "2 days"). */
	public static UUID sell(JdbcTemplate jdbc, UUID storeId, int menuId, String displayName, String publishedAgo) {
		return jdbc.queryForObject("""
			insert into store_menus(store_id, menu_id, display_name, source_type, source_url, source_published_at,
			  first_seen_on, last_verified_at, published_at, first_published_at)
			values (?, ?, ?, 'PUBLIC_POST', ?, now() - interval '1 day',
			  current_date, now(), now() - ?::interval, now() - ?::interval) returning id
			""", UUID.class, storeId, menuId, displayName, "https://post/" + UUID.randomUUID(), publishedAgo,
				publishedAgo);
	}

	public static void chainNote(JdbcTemplate jdbc, int menuId, String brand, String url, LocalDate checkedOn) {
		jdbc.update("insert into menu_chain_notes(menu_id, brand_name, source_url, checked_on) values (?, ?, ?, ?)",
				menuId, brand, url, checkedOn);
	}
}
