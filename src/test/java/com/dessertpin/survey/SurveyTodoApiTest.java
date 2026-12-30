package com.dessertpin.survey;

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
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SurveyTodoApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-30T03:00:00Z");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	AdminLogin admin;

	int trending;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
		trending = SurveyFixtures.menu(jdbc, "trend", "TRENDING");
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	// 사흘 전에 조사해 기한이 남은 WEEKLY 매장.
	private UUID freshStore() {
		UUID id = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set last_checked_at = ? where id = ?", Timestamp.from(ago(3)), id);
		return id;
	}

	private static Instant ago(int days) {
		return NOW.minus(Duration.ofDays(days));
	}

	private void listing(UUID storeId, int menuId, String verifiedBy) {
		jdbc.update("""
			insert into store_menus(store_id, menu_id, source_type, last_verified_at, verified_by)
			values (?, ?, 'VISIT', ?, ?)
			""", storeId, menuId, Timestamp.from(ago(2)), verifiedBy);
	}

	private void autoHidden(UUID storeId, int menuId, Instant hiddenAt) {
		jdbc.update("""
			insert into store_menus(store_id, menu_id, source_type, last_verified_at, verified_by,
			  hidden_at, hidden_reason, auto_hidden_at, auto_miss_count)
			values (?, ?, 'VISIT', ?, 'AUTO', ?, 'STALE', ?, 2)
			""", storeId, menuId, Timestamp.from(ago(40)), Timestamp.from(hiddenAt), Timestamp.from(hiddenAt));
	}

	private ResultActions todo() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/survey?due=true"))).andExpect(status().isOk());
	}

	@Test
	void 자동_숨김된_유행_메뉴_매장이_할_일에_나온다() throws Exception {
		UUID store = freshStore();
		freshStore();
		autoHidden(store, trending, ago(1));

		todo().andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(store.toString()))
				.andExpect(jsonPath("$.stores[0].todoReasons", contains("AUTO_HIDDEN")))
				.andExpect(jsonPath("$.counts.todo").value(1))
				.andExpect(jsonPath("$.counts.total").value(2));
	}

	@Test
	void 유행이_아닌_메뉴의_자동_숨김은_할_일이_아니다() throws Exception {
		int steady = SurveyFixtures.menu(jdbc, "steady", "STEADY");
		autoHidden(freshStore(), steady, ago(1));

		todo().andExpect(jsonPath("$.stores").isEmpty()).andExpect(jsonPath("$.counts.todo").value(0));
	}

	@Test
	void 십오일_지난_자동_숨김은_빠진다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set last_checked_at = ? where id = ?", Timestamp.from(ago(16)), store);
		autoHidden(store, trending, ago(15));

		todo().andExpect(jsonPath("$.stores").isEmpty()).andExpect(jsonPath("$.counts.todo").value(0));
	}

	@Test
	void 숨긴_뒤_사람이_조사하면_빠진다() throws Exception {
		UUID store = freshStore();
		autoHidden(store, trending, ago(2));
		jdbc.update("update stores set last_partial_checked_at = ? where id = ?", Timestamp.from(ago(1)), store);

		todo().andExpect(jsonPath("$.stores").isEmpty());
	}

	@Test
	void 판매_종료나_운영자_숨김에_남은_자동_숨김_시각은_할_일이_아니다() throws Exception {
		UUID ended = freshStore();
		autoHidden(ended, trending, ago(1));
		jdbc.update("update store_menus set is_active = false where store_id = ?", ended);
		UUID admin = freshStore();
		autoHidden(admin, trending, ago(1));
		jdbc.update("update store_menus set hidden_reason = 'ADMIN' where store_id = ?", admin);

		todo().andExpect(jsonPath("$.stores").isEmpty());
	}

	@Test
	void 미조사_WEEKLY_매장은_할_일이_아니다() throws Exception {
		SurveyFixtures.independentStore(jdbc);

		todo().andExpect(jsonPath("$.stores").isEmpty())
				.andExpect(jsonPath("$.counts.todo").value(0))
				.andExpect(jsonPath("$.counts.unchecked").value(1));
	}

	@Test
	void 기한_지난_FREQUENT_매장은_할_일이다() throws Exception {
		UUID frequent = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set check_tier = 'FREQUENT' where id = ?", frequent);
		UUID notDue = freshStore();
		jdbc.update("update stores set check_tier = 'FREQUENT', last_checked_at = ? where id = ?",
				Timestamp.from(NOW), notDue);

		todo().andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(frequent.toString()))
				.andExpect(jsonPath("$.stores[0].todoReasons", contains("FREQUENT")));
	}

	@Test
	void 제보_재확인은_할_일이다() throws Exception {
		UUID store = freshStore();
		jdbc.update("insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, ?, 'ENDED')",
				store, trending, Timestamp.from(ago(1)));

		todo().andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].todoReasons", contains("REPORT")));
	}

	@Test
	void 사유는_여럿일_수_있다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set check_tier = 'FREQUENT' where id = ?", store);
		autoHidden(store, trending, ago(1));
		jdbc.update("insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, ?, 'ENDED')",
				store, trending, Timestamp.from(ago(1)));

		todo().andExpect(jsonPath("$.stores[0].todoReasons", contains("AUTO_HIDDEN", "REPORT", "FREQUENT")));
	}

	@Test
	void 전체_보기에서도_할_일_사유가_나오고_아니면_빈_목록() throws Exception {
		UUID plain = freshStore();
		UUID hidden = freshStore();
		autoHidden(hidden, trending, ago(1));

		mvc.perform(admin.auth(get("/api/admin/survey"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(2))
				.andExpect(jsonPath("$.stores[?(@.id == '" + plain + "')].todoReasons[0]").isEmpty())
				.andExpect(jsonPath("$.stores[?(@.id == '" + hidden + "')].todoReasons[0]").value("AUTO_HIDDEN"))
				.andExpect(jsonPath("$.counts.todo").value(1));
	}

	@Test
	void 판매_기록에_확인_출처가_나온다() throws Exception {
		listing(freshStore(), trending, "AUTO");

		mvc.perform(admin.auth(get("/api/admin/survey"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.stores[0].listings[0].verifiedBy").value("AUTO"));
	}
}
