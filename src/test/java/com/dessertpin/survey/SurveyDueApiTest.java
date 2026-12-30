package com.dessertpin.survey;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SurveyDueApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	AdminLogin admin;

	UUID unchecked;
	UUID overdue;
	UUID fresh;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
		// 등록 순서를 기한 순서와 다르게 두어 정렬을 확인한다.
		fresh = SurveyFixtures.independentStore(jdbc);
		overdue = SurveyFixtures.independentStore(jdbc);
		unchecked = SurveyFixtures.independentStore(jdbc);
		SurveyFixtures.store(jdbc, "CONVENIENCE", "ACTIVE");
		// 기한이 할 일이 되는 것은 FREQUENT 매장뿐이다.
		jdbc.update("update stores set check_tier = 'FREQUENT'");
		checkedAt(overdue, NOW.minus(Duration.ofDays(8)));
		checkedAt(fresh, NOW.minus(Duration.ofDays(1)));
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	private void checkedAt(UUID storeId, Instant at) {
		jdbc.update("update stores set last_checked_at = ? where id = ?", Timestamp.from(at), storeId);
	}

	private ResultActions survey(String query) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/survey" + query))).andExpect(status().isOk());
	}

	private static void expectCounts(ResultActions result, int unchecked, int overdue, int total, int todo)
			throws Exception {
		result.andExpect(jsonPath("$.counts.todo").value(todo))
				.andExpect(jsonPath("$.counts.unchecked").value(unchecked))
				.andExpect(jsonPath("$.counts.overdue").value(overdue))
				.andExpect(jsonPath("$.counts.total").value(total));
	}

	@Test
	void 기한_지난_FREQUENT_매장만_거르고_개수는_전체를_센다() throws Exception {
		ResultActions result = survey("?due=true")
				.andExpect(jsonPath("$.stores.length()").value(2))
				.andExpect(jsonPath("$.stores[0].id").value(unchecked.toString()))
				.andExpect(jsonPath("$.stores[1].id").value(overdue.toString()))
				.andExpect(jsonPath("$.stores[0].todoReasons[0]").value("FREQUENT"));
		expectCounts(result, 1, 1, 3, 2);
	}

	@Test
	void 기한_지난_WEEKLY_매장은_할_일이_아니지만_개수에는_든다() throws Exception {
		jdbc.update("update stores set check_tier = 'WEEKLY'");
		ResultActions result = survey("?due=true").andExpect(jsonPath("$.stores").isEmpty());
		expectCounts(result, 1, 1, 3, 0);
	}

	@Test
	void due를_생략하면_모두_보여주고_개수는_같다() throws Exception {
		ResultActions result = survey("")
				.andExpect(jsonPath("$.stores.length()").value(3))
				.andExpect(jsonPath("$.stores[0].id").value(unchecked.toString()))
				.andExpect(jsonPath("$.stores[1].id").value(overdue.toString()))
				.andExpect(jsonPath("$.stores[2].id").value(fresh.toString()))
				.andExpect(jsonPath("$.stores[2].todoReasons").isEmpty());
		expectCounts(result, 1, 1, 3, 2);
	}

	@Test
	void 상권_필터_뒤에_개수를_세고_기한을_거른다() throws Exception {
		int area = jdbc.queryForObject("insert into areas(slug, name, center_lat, center_lng) "
				+ "values ('x','x',37.5,126.8) returning id", Integer.class);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", unchecked, area);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", fresh, area);
		ResultActions result = survey("?areaId=" + area + "&due=true")
				.andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(unchecked.toString()));
		expectCounts(result, 1, 0, 2, 1);
	}

	@Test
	void 할_일이_없으면_빈_목록과_개수를_준다() throws Exception {
		checkedAt(unchecked, NOW);
		checkedAt(overdue, NOW);
		ResultActions result = survey("?due=true").andExpect(jsonPath("$.stores").isEmpty());
		expectCounts(result, 0, 0, 3, 0);
	}
}
