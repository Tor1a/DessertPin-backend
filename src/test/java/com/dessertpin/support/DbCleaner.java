package com.dessertpin.support;

import org.springframework.jdbc.core.JdbcTemplate;

// 테스트 사이에 모든 업무 테이블을 비운다. 새 테이블이 생기면 여기에 추가한다.
public final class DbCleaner {

	private DbCleaner() {
	}

	public static void clean(JdbcTemplate jdbc) {
		jdbc.execute("TRUNCATE blog_recheck_runs, search_query_decisions, usage_events, store_rechecks, reports, area_requests, arrival_alerts, search_events, menu_checks, store_menus, "
			+ "discovery_runs, discovery_term_daily, discovery_terms, discovery_posts, "
			+ "menu_photos, menu_status_changes, menu_chain_notes, menu_signals, menu_trend_snapshots, menu_terms, store_areas, stores, areas, menus "
			+ "RESTART IDENTITY CASCADE");
	}
}
