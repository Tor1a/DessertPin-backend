package com.dessertpin.trend;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

/** 빈 테스트 DB에는 V8이 이미 돌았으므로, 행을 넣고 V8 파일의 SQL을 한 번 더 실행해 본다. */
class ExternalDemandBackfillTest extends IntegrationTest {

	static final String DATALAB = "https://datalab.naver.com/keyword/trendSearch.naver";

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
	}

	int menu(String name) {
		return jdbc.queryForObject("insert into menus (slug, name) values (?, ?) returning id", Integer.class, name,
				name);
	}

	long signal(int menuId, String type, String sourceKey, String evidenceUrl, String observedAt) {
		return jdbc.queryForObject("insert into menu_signals (menu_id, signal_type, source_key, evidence_url,"
				+ " observed_at) values (?, ?, ?, ?, ?::timestamptz) returning id", Long.class, menuId, type,
				sourceKey, evidenceUrl, observedAt);
	}

	void snapshot(int menuId, String source, String lastSignalObservedAt) {
		jdbc.update("insert into menu_trend_snapshots (menu_id, source, fetched_at, recent_avg, baseline_avg,"
				+ " is_rising, weekly_averages, keywords, last_signal_observed_at)"
				+ " values (?, ?, now(), 0, 0, false, '{}', '{}', ?::timestamptz)", menuId, source,
				lastSignalObservedAt);
	}

	Instant time(String sql, Object id) {
		Timestamp value = jdbc.queryForObject(sql, Timestamp.class, id);
		return value == null ? null : value.toInstant();
	}

	Instant observedAt(long signalId) {
		return time("select observed_at from menu_signals where id = ?", signalId);
	}

	Instant firstSignalAt(int menuId) {
		return time("select first_signal_at from menus where id = ?", menuId);
	}

	Instant lastRecorded(int menuId) {
		return time("select last_signal_observed_at from menu_trend_snapshots where menu_id = ?", menuId);
	}

	void migrate() throws IOException {
		jdbc.execute(new ClassPathResource("db/migration/V8__external_demand_observed_at_end.sql")
				.getContentAsString(StandardCharsets.UTF_8));
	}

	@Test
	void 자동_외부_수요의_관찰_시각만_6일_뒤로_옮긴다() throws IOException {
		int a = menu("a");
		long auto = signal(a, "EXTERNAL_DEMAND", "naver-datalab", DATALAB, "2026-12-13T15:00:00Z");
		long manual = signal(a, "EXTERNAL_DEMAND", null, null, "2026-12-15T00:00:00Z");
		long otherSource = signal(a, "EXTERNAL_DEMAND", "google", DATALAB, "2026-12-16T00:00:00Z");
		long otherUrl = signal(a, "EXTERNAL_DEMAND", "naver-datalab", "https://example.com", "2026-12-17T00:00:00Z");
		long otherType = signal(a, "INTERNAL_DEMAND", "naver-datalab", DATALAB, "2026-12-18T00:00:00Z");
		snapshot(a, "naver-datalab", "2026-12-13T15:00:00Z");
		int b = menu("b");
		signal(b, "EXTERNAL_DEMAND", "naver-datalab", DATALAB, "2026-12-13T15:00:00Z");
		snapshot(b, "naver-datalab", null);
		int c = menu("c");
		snapshot(c, "other", "2026-12-13T15:00:00Z");

		migrate();

		assertThat(observedAt(auto)).isEqualTo(Instant.parse("2026-12-19T15:00:00Z"));
		assertThat(observedAt(manual)).isEqualTo(Instant.parse("2026-12-15T00:00:00Z"));
		assertThat(observedAt(otherSource)).isEqualTo(Instant.parse("2026-12-16T00:00:00Z"));
		assertThat(observedAt(otherUrl)).isEqualTo(Instant.parse("2026-12-17T00:00:00Z"));
		assertThat(observedAt(otherType)).isEqualTo(Instant.parse("2026-12-18T00:00:00Z"));
		assertThat(lastRecorded(a)).isEqualTo(Instant.parse("2026-12-19T15:00:00Z"));
		assertThat(lastRecorded(b)).isNull();
		assertThat(lastRecorded(c)).isEqualTo(Instant.parse("2026-12-13T15:00:00Z"));
		// 수동 행이 옮긴 자동 행보다 이르면 그 값이 첫 신호 시각이다.
		assertThat(firstSignalAt(a)).isEqualTo(Instant.parse("2026-12-15T00:00:00Z"));
		assertThat(firstSignalAt(b)).isEqualTo(Instant.parse("2026-12-19T15:00:00Z"));
		assertThat(firstSignalAt(c)).isNull();
	}
}
