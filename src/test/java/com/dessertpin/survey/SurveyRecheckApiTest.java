package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SurveyRecheckApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired SurveyService surveys;

	AdminLogin admin;
	int menu;
	int other;

	@BeforeEach
	void setUp() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
		menu = SurveyFixtures.menu(jdbc, "meringue", "TRENDING");
		other = SurveyFixtures.menu(jdbc, "cookie", "CANDIDATE");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private UUID freshStore() {
		UUID id = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set last_checked_at = ? where id = ?",
				Timestamp.from(NOW.minus(Duration.ofDays(1))), id);
		return id;
	}

	private void recheck(UUID storeId, int menuId, String kind, Duration ago) {
		jdbc.update("insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, ?, ?)",
				storeId, menuId, NOW.minus(ago).atOffset(ZoneOffset.UTC), kind);
	}

	private List<Integer> recheckMenus(UUID storeId) {
		return jdbc.queryForList("select menu_id from store_rechecks where store_id = ? order by menu_id",
				Integer.class, storeId);
	}

	private ResultActions survey(String query) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/survey" + query))).andExpect(status().isOk());
	}

	private void submit(UUID storeId, CheckEntry... entries) {
		surveys.submit(storeId, UUID.randomUUID(), List.of(entries));
	}

	@Test
	void recheckStoreIncludedInTodoFilterAndFirst() throws Exception {
		UUID unchecked = SurveyFixtures.independentStore(jdbc);
		UUID newer = freshStore();
		UUID older = freshStore();
		UUID plain = freshStore();
		recheck(newer, menu, "ENDED", Duration.ofHours(1));
		recheck(older, other, "ENDED", Duration.ofMinutes(10));
		recheck(older, menu, "NEW_STORE", Duration.ofHours(2));

		// 미조사 WEEKLY 매장은 할 일이 아니다.
		survey("?due=true")
				.andExpect(jsonPath("$.stores[*].id", contains(older.toString(), newer.toString())))
				.andExpect(jsonPath("$.stores[0].rechecks[*].menuId", contains(menu, other)))
				.andExpect(jsonPath("$.stores[0].rechecks[0].menuName").value("meringue-이름"))
				.andExpect(jsonPath("$.stores[0].rechecks[0].kind").value("NEW_STORE"))
				.andExpect(jsonPath("$.stores[0].rechecks[0].requestedAt").value("2026-12-28T01:00:00Z"))
				.andExpect(jsonPath("$.stores[0].todoReasons", contains("REPORT")))
				.andExpect(jsonPath("$.counts.todo").value(2))
				.andExpect(jsonPath("$.counts.unchecked").value(1))
				.andExpect(jsonPath("$.counts.overdue").value(0))
				.andExpect(jsonPath("$.counts.total").value(4));

		survey("").andExpect(jsonPath("$.stores[*].id",
				contains(older.toString(), newer.toString(), unchecked.toString(), plain.toString())))
				.andExpect(jsonPath("$.stores[2].rechecks").isArray())
				.andExpect(jsonPath("$.stores[2].rechecks").isEmpty());
	}

	@Test
	void checkOnRecheckedMenuClearsIt() {
		UUID partial = freshStore();
		UUID full = freshStore();
		recheck(partial, menu, "ENDED", Duration.ofHours(1));
		recheck(full, menu, "ENDED", Duration.ofHours(1));
		recheck(full, other, "NEW_STORE", Duration.ofHours(1));

		submit(partial, SurveyFixtures.entry(menu, CheckResult.INCONCLUSIVE));
		submit(full, SurveyFixtures.visit(menu), SurveyFixtures.entry(other, CheckResult.NOT_FOUND));

		assertThat(recheckMenus(partial)).isEmpty();
		assertThat(recheckMenus(full)).isEmpty();
	}

	@Test
	void checkOnOtherMenuKeepsRecheck() {
		UUID store = freshStore();
		UUID elsewhere = freshStore();
		recheck(store, menu, "ENDED", Duration.ofHours(1));
		recheck(elsewhere, other, "ENDED", Duration.ofHours(1));

		submit(store, SurveyFixtures.entry(other, CheckResult.NOT_FOUND));

		assertThat(recheckMenus(store)).containsExactly(menu);
		assertThat(recheckMenus(elsewhere)).containsExactly(other);
	}
}
