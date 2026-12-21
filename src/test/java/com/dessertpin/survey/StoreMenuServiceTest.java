package com.dessertpin.survey;

import static com.dessertpin.survey.SurveyFixtures.independentStore;
import static com.dessertpin.survey.SurveyFixtures.menu;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.RecordingPageRevalidator;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class StoreMenuServiceTest extends IntegrationTest {

	static final Instant T0 = Instant.parse("2026-12-21T03:00:00Z");

	@Autowired
	StoreMenuService service;

	@Autowired
	SurveyService surveyService;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	MutableClock clock;

	UUID storeMenuId;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		clock.set(T0);
		UUID store = independentStore(jdbc);
		int menu = menu(jdbc, "dujjonku", "TRENDING");
		surveyService.submit(store, UUID.randomUUID(), List.of(SurveyFixtures.visit(menu)));
		storeMenuId = jdbc.queryForObject("select id from store_menus", UUID.class);
		revalidator.reset();
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	Map<String, Object> row() {
		return jdbc.queryForMap("select * from store_menus where id = ?", storeMenuId);
	}

	@Test
	void 운영자가_내리면_ADMIN으로_숨기고_재생성을_요청한다() {
		service.setHidden(storeMenuId, true);
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
		assertThat(((java.sql.Timestamp) row().get("hidden_at")).toInstant()).isEqualTo(T0);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku");
	}

	@Test
	void STALE을_ADMIN으로_덮어쓴다() {
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'STALE'");
		service.setHidden(storeMenuId, true);
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
	}

	@Test
	void 다시_올리면_숨김이_풀린다() {
		service.setHidden(storeMenuId, true);
		revalidator.reset();
		service.setHidden(storeMenuId, false);
		assertThat(row().get("hidden_at")).isNull();
		assertThat(row().get("hidden_reason")).isNull();
		assertThat(revalidator.calls()).hasSize(1);
	}

	@Test
	void 없는_판매_관계는_STORE_MENU_NOT_FOUND() {
		assertThatThrownBy(() -> service.setHidden(UUID.randomUUID(), true))
			.isInstanceOf(StoreMenuNotFoundException.class);
	}
}
