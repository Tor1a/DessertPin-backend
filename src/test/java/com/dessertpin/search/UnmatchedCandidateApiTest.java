package com.dessertpin.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.menu.TermNormalizer;
import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class UnmatchedCandidateApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
	private static final LocalDate TODAY = LocalDate.ofInstant(NOW, ZoneId.of("Asia/Seoul"));

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.reset();
		clock.set(NOW);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private int menu(String slug, String name, String status) {
		int id = PublicFixtures.menu(jdbc, slug, name, status);
		alias(id, name);
		return id;
	}

	private void alias(int menuId, String term) {
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) values (?, ?, 'ALIAS')",
				TermNormalizer.normalize(term), menuId);
	}

	private long discovery(String term, int recentPosts) {
		long id = jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, classification, decision) "
				+ "values (?, ?, 'MENU', 'PENDING') returning id", Long.class, term, TODAY.minusDays(3));
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values (?, ?, ?)", id, TODAY,
				recentPosts);
		return id;
	}

	private void searched(String query) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) values (?, 0, ?)",
				TermNormalizer.normalize(query), NOW.minus(Duration.ofHours(1)).atOffset(ZoneOffset.UTC));
	}

	private List<Map<String, Object>> candidates(String query) throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);
		String json = mvc.perform(admin.auth(get("/api/admin/searches/unmatched"))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		List<List<Map<String, Object>>> found = JsonPath.read(json,
				"$[?(@.query == '" + TermNormalizer.normalize(query) + "')].candidates");
		assertThat(found).hasSize(1);
		return found.getFirst();
	}

	private static Map<String, Object> match(String kind, Number id, String name) {
		return Map.of("kind", kind, "id", id.intValue(), "name", name);
	}

	@Test
	void 후보_메뉴_이름과_겹치면_MENU로_싣는다() throws Exception {
		int id = menu("dubai-cookie", "두바이쫀득쿠키", "CANDIDATE");
		searched("두바이쫀득");

		assertThat(candidates("두바이쫀득")).containsExactly(match("MENU", id, "두바이쫀득쿠키"));
	}

	@Test
	void 검색어가_후보를_포함해도_겹침() throws Exception {
		int id = menu("dubai-cookie", "두바이쫀득쿠키", "CANDIDATE");
		searched("두바이쫀득쿠키맛집");

		assertThat(candidates("두바이쫀득쿠키맛집")).containsExactly(match("MENU", id, "두바이쫀득쿠키"));
	}

	@Test
	void 후보_별칭으로도_겹친다() throws Exception {
		int id = menu("dubai-cookie", "두바이쫀득쿠키", "CANDIDATE");
		alias(id, "두쫀쿠");
		searched("두쫀쿠");

		assertThat(candidates("두쫀쿠")).containsExactly(match("MENU", id, "두바이쫀득쿠키"));
	}

	@Test
	void 공개_메뉴는_후보가_아니다() throws Exception {
		menu("dubai-cookie", "두바이쫀득쿠키", "TRENDING");
		searched("두바이쫀득");

		assertThat(candidates("두바이쫀득")).isEmpty();
	}

	@Test
	void 새_후보_화면의_단어와_겹치면_DISCOVERY() throws Exception {
		long id = discovery("두바이쫀득쿠키", 8);
		discovery("머랭쿠키", 7);
		searched("두바이쫀득");
		searched("머랭");

		assertThat(candidates("두바이쫀득")).containsExactly(match("DISCOVERY", id, "두바이쫀득쿠키"));
		assertThat(candidates("머랭")).isEmpty();
	}

	@Test
	void 정렬과_최대_5개() throws Exception {
		int second = menu("cream-b", "크림빵나", "CANDIDATE");
		int first = menu("cream-a", "크림빵가", "CANDIDATE");
		discovery("크림빵바", 20);
		long d3 = discovery("크림빵마", 11);
		long d2 = discovery("크림빵라", 10);
		long d1 = discovery("크림빵다", 9);
		searched("크림빵");

		assertThat(candidates("크림빵")).containsExactly(match("MENU", first, "크림빵가"), match("MENU", second, "크림빵나"),
				match("DISCOVERY", d1, "크림빵다"), match("DISCOVERY", d2, "크림빵라"), match("DISCOVERY", d3, "크림빵마"));
	}

	@Test
	void 퍼센트와_밑줄은_글자_그대로() throws Exception {
		int id = menu("special", "a_b%쿠키", "CANDIDATE");
		menu("plain", "axbzz", "CANDIDATE");
		searched("ab쿠키");
		searched("a_b%");

		assertThat(candidates("ab쿠키")).isEmpty();
		assertThat(candidates("a_b%")).containsExactly(match("MENU", id, "a_b%쿠키"));
	}

	@Test
	void 공개_검색_응답과_기록은_후보와_무관() throws Exception {
		int id = menu("dubai-cookie", "두바이쫀득쿠키", "CANDIDATE");
		String withCandidate = publicSearch("두바이쫀득");

		jdbc.update("delete from menu_terms where menu_id = ?", id);
		jdbc.update("delete from menus where id = ?", id);
		String withoutCandidate = publicSearch("두바이쫀득");

		assertThat(withCandidate).isEqualTo(withoutCandidate);
		List<Map<String, Object>> events = jdbc
				.queryForList("select menu_id, result_count from search_events order by id");
		assertThat(events).hasSize(2);
		assertThat(events.get(0)).isEqualTo(events.get(1));
	}

	private String publicSearch(String q) throws Exception {
		return mvc.perform(get("/api/public/search").param("q", q)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}
}
