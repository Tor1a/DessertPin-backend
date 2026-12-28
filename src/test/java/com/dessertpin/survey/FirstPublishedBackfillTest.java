package com.dessertpin.survey;

import static com.dessertpin.survey.SurveyFixtures.independentStore;
import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 빈 테스트 DB에는 V10이 이미 돌았으므로, 열을 지우고 행을 넣은 뒤 V10 파일의 SQL을 다시 실행해 본다.
 * 스키마 변경까지 트랜잭션과 함께 되돌린다.
 */
@Transactional
class FirstPublishedBackfillTest extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		jdbc.execute("alter table store_menus drop column first_published_at");
		jdbc.execute("alter table menus drop column first_published_at");
	}

	int menu(String name, String status, String trendingAt, String statusChangedAt) {
		return jdbc.queryForObject("insert into menus (slug, name, status, trending_at, status_changed_at)"
				+ " values (?, ?, ?, ?::timestamptz, ?::timestamptz) returning id", Integer.class, name, name, status,
				trendingAt, statusChangedAt);
	}

	UUID line(UUID storeId, int menuId, String publishedAt) {
		return jdbc.queryForObject("insert into store_menus (store_id, menu_id, source_type, published_at)"
				+ " values (?, ?, 'VISIT', ?::timestamptz) returning id", UUID.class, storeId, menuId, publishedAt);
	}

	Instant firstPublishedAt(String table, Object id) {
		Timestamp value = jdbc.queryForObject("select first_published_at from " + table + " where id = ?",
				Timestamp.class, id);
		return value == null ? null : value.toInstant();
	}

	@Test
	void 기존_판매_줄과_공개한_메뉴의_최초_공개_시각을_채운다() throws IOException {
		int candidate = menu("candidate", "CANDIDATE", null, "2026-12-01T00:00:00Z");
		int trending = menu("trending", "TRENDING", "2026-12-02T00:00:00Z", "2026-12-03T00:00:00Z");
		int steady = menu("steady", "STEADY", null, "2026-12-04T00:00:00Z");
		int archived = menu("archived", "ARCHIVED", "2026-12-05T00:00:00Z", "2026-12-06T00:00:00Z");
		UUID store = independentStore(jdbc);
		UUID published = line(store, trending, "2026-12-07T00:00:00Z");
		UUID unpublished = line(store, steady, null);

		jdbc.execute(new ClassPathResource("db/migration/V10__first_published_at.sql")
				.getContentAsString(StandardCharsets.UTF_8));

		assertThat(firstPublishedAt("store_menus", published)).isEqualTo(Instant.parse("2026-12-07T00:00:00Z"));
		assertThat(firstPublishedAt("store_menus", unpublished)).isNull();
		assertThat(firstPublishedAt("menus", candidate)).isNull();
		assertThat(firstPublishedAt("menus", trending)).isEqualTo(Instant.parse("2026-12-02T00:00:00Z"));
		assertThat(firstPublishedAt("menus", steady)).isEqualTo(Instant.parse("2026-12-04T00:00:00Z"));
		assertThat(firstPublishedAt("menus", archived)).isEqualTo(Instant.parse("2026-12-05T00:00:00Z"));
	}
}
