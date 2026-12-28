package com.dessertpin.survey;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// 조사 테스트가 공유하는 데이터 준비·조회 도구. 매장·메뉴는 SQL로 직접 넣는다.
final class SurveyFixtures {

	private SurveyFixtures() {
	}

	static UUID store(JdbcTemplate jdbc, String type, String status) {
		return jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', '서울', 37.5, 126.8, ?, ?, true) returning id
			""", UUID.class, type, status);
	}

	static UUID independentStore(JdbcTemplate jdbc) {
		return store(jdbc, "INDEPENDENT", "ACTIVE");
	}

	static int menu(JdbcTemplate jdbc, String slug, String status) {
		return jdbc.queryForObject("""
			insert into menus(slug, name, status) values (?, ?, ?) returning id
			""", Integer.class, slug, slug + "-이름", status);
	}

	static CheckEntry entry(int menuId, CheckResult result) {
		return new CheckEntry(menuId, result, null, null, null, null, null, null);
	}

	static CheckEntry visit(int menuId) {
		return new CheckEntry(menuId, CheckResult.FOUND, SourceType.VISIT, null, null, null, null, null);
	}

	static CheckEntry post(int menuId, String url, Instant publishedAt) {
		return new CheckEntry(menuId, CheckResult.FOUND, SourceType.PUBLIC_POST, url, publishedAt, null, null, null);
	}

	static int count(JdbcTemplate jdbc, String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}
}
