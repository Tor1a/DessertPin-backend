package com.dessertpin.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.Signals;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class DashboardApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");
	private static final LocalDate TODAY = LocalDate.ofInstant(NOW, ZoneId.of("Asia/Seoul"));

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	AdminLogin admin;

	@BeforeEach
	void setUp() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private UUID store(String name, String type, Instant lastCheckedAt) {
		return jdbc.queryForObject("""
				insert into stores(name, address, lat, lng, store_type, status, is_published, last_checked_at)
				values (?, '서울', 37.5, 126.8, ?, 'ACTIVE', true, ?) returning id
				""", UUID.class, name, type, lastCheckedAt == null ? null : Timestamp.from(lastCheckedAt));
	}

	private ResultActions dashboard() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/dashboard"))).andExpect(status().isOk());
	}

	private <T> T read(String url, String path) throws Exception {
		String json = mvc.perform(admin.auth(get(url))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(json, path);
	}

	@Test
	void 조사_칸은_조사_화면과_같은_수() throws Exception {
		store("C", "INDEPENDENT", NOW.minus(Duration.ofDays(1)));
		UUID b = store("B", "INDEPENDENT", NOW.minus(Duration.ofDays(8)));
		UUID a = store("A", "INDEPENDENT", null);
		store("체인", "CHAIN", null);

		dashboard()
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.survey.unchecked").value(1))
				.andExpect(jsonPath("$.survey.overdue").value(1))
				.andExpect(jsonPath("$.survey.top[*].name", contains("A", "B")))
				.andExpect(jsonPath("$.survey.top[0].storeId").value(a.toString()))
				.andExpect(jsonPath("$.survey.top[0].lastCheckedAt").value(nullValue()))
				.andExpect(jsonPath("$.survey.top[0].dueAt").value(nullValue()))
				.andExpect(jsonPath("$.survey.top[1].storeId").value(b.toString()))
				.andExpect(jsonPath("$.survey.top[1].lastCheckedAt").value("2026-12-20T03:00:00Z"));

		Map<String, Integer> counts = read("/api/admin/survey", "$.counts");
		assertThat(counts).containsEntry("unchecked", 1).containsEntry("overdue", 1);
		String dueAt = read("/api/admin/dashboard", "$.survey.top[1].dueAt");
		List<String> surveyDueAt = read("/api/admin/survey", "$.stores[?(@.id == '" + b + "')].dueAt");
		assertThat(surveyDueAt).containsExactly(dueAt);
	}

	@Test
	void 기한_지난_매장은_기한이_이른_순() throws Exception {
		// 등록 순서를 기한 순서와 반대로 둔다.
		store("나중", "INDEPENDENT", NOW.minus(Duration.ofDays(20)));
		store("먼저", "INDEPENDENT", NOW.minus(Duration.ofDays(40)));

		dashboard().andExpect(jsonPath("$.survey.top[*].name", contains("먼저", "나중")));
	}

	@Test
	void top은_5곳까지() throws Exception {
		for (int i = 0; i < 7; i++) {
			store("가게" + i, "INDEPENDENT", null);
		}

		dashboard()
				.andExpect(jsonPath("$.survey.unchecked").value(7))
				.andExpect(jsonPath("$.survey.top.length()").value(5));
	}

	@Test
	void 승격_가능한_후보만() throws Exception {
		clock.reset(); // 신호의 observed_at은 DB의 now()라 실제 시각으로 판정한다.
		int second = PublicFixtures.menu(jdbc, "x-b", "후보나", "CANDIDATE");
		int first = PublicFixtures.menu(jdbc, "x-a", "후보가", "CANDIDATE");
		int single = PublicFixtures.menu(jdbc, "y", "후보다", "CANDIDATE");
		int trending = PublicFixtures.menu(jdbc, "t", "유행", "TRENDING");
		Signals.qualify(jdbc, second);
		Signals.qualify(jdbc, first);
		Signals.qualify(jdbc, trending);
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())",
				single);

		dashboard()
				.andExpect(jsonPath("$.promotable[*].id", contains(first, second)))
				.andExpect(jsonPath("$.promotable[*].name", contains("후보가", "후보나")));
	}

	@Test
	void 새_후보_수는_새_후보_목록과_같다() throws Exception {
		discovery("두바이쫀득쿠키", 9);
		discovery("머랭쿠키", 8);
		discovery("드문단어", 1);

		List<Object> items = read("/api/admin/discoveries", "$.items");
		assertThat(items).hasSize(2);
		dashboard().andExpect(jsonPath("$.discoveries.pending").value(items.size()));
	}

	@Test
	void 검색어_수는_검색어_목록과_같다() throws Exception {
		PublicFixtures.menu(jdbc, "dubai", "두바이쫀득쿠키", "CANDIDATE");
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) "
				+ "select '두바이쫀득쿠키', id, 'ALIAS' from menus where slug = 'dubai'");
		searched("두바이쫀득");
		searched("없는메뉴");
		searched("없는간식");

		List<Object> all = read("/api/admin/searches/unmatched", "$");
		List<Object> withCandidates = read("/api/admin/searches/unmatched", "$[?(@.candidates.length() > 0)]");
		assertThat(all).hasSize(3);
		assertThat(withCandidates).hasSize(1);
		dashboard()
				.andExpect(jsonPath("$.searches.unmatched").value(all.size()))
				.andExpect(jsonPath("$.searches.withCandidates").value(withCandidates.size()));
	}

	@Test
	void 로그인_없이_401() throws Exception {
		mvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());
	}

	private void discovery(String term, int recentPosts) {
		long id = jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, classification, decision) "
				+ "values (?, ?, 'MENU', 'PENDING') returning id", Long.class, term, TODAY.minusDays(3));
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values (?, ?, ?)", id, TODAY,
				recentPosts);
	}

	private void searched(String query) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) values (?, 0, ?)", query,
				NOW.minus(Duration.ofHours(1)).atOffset(ZoneOffset.UTC));
	}
}
