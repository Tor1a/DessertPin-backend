package com.dessertpin.search.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SearchDecisionApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");
	private static final LocalDate TODAY = LocalDate.ofInstant(NOW, ZoneId.of("Asia/Seoul"));
	private static final String URL = "/api/admin/searches/decisions";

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

	private void searched(String query, Duration ago) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) values (?, 0, ?)", query,
				NOW.minus(ago).atOffset(ZoneOffset.UTC));
	}

	private void searched(String query) {
		searched(query, Duration.ofHours(1));
	}

	private int menu(String slug, String name, String status) {
		int id = PublicFixtures.menu(jdbc, slug, name, status);
		alias(id, name.replace(" ", ""));
		return id;
	}

	private void alias(int menuId, String term) {
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) values (?, ?, 'ALIAS')", term, menuId);
	}

	private long discovery(String term, String decision) {
		long id = jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, classification, decision) "
				+ "values (?, ?, 'MENU', ?) returning id", Long.class, term, TODAY.minusDays(3), decision);
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values (?, ?, 10)", id, TODAY);
		return id;
	}

	private ResultActions decide(String body) throws Exception {
		return mvc.perform(admin.auth(post(URL)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions register(String query, String name, String slug) throws Exception {
		return decide("{\"query\":\"" + query + "\",\"action\":\"REGISTERED\",\"name\":\"" + name + "\",\"slug\":\""
				+ slug + "\"}");
	}

	private ResultActions onMenu(String query, String action, int menuId) throws Exception {
		return decide("{\"query\":\"" + query + "\",\"action\":\"" + action + "\",\"menuId\":" + menuId + "}");
	}

	private ResultActions dismiss(String query) throws Exception {
		return decide("{\"query\":\"" + query + "\",\"action\":\"DISMISSED\"}");
	}

	private ResultActions unmatched() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/searches/unmatched"))).andExpect(status().isOk());
	}

	private int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	private List<String> aliases(int menuId) {
		return jdbc.queryForList("select term_normalized from menu_terms where menu_id = ? and relation = 'ALIAS'",
				String.class, menuId);
	}

	private Map<String, Object> discoveryRow(long id) {
		return jdbc.queryForMap("select decision, menu_id from discovery_terms where id = ?", id);
	}

	@Test
	void 후보로_등록하면_메뉴와_별칭이_생기고_목록에서_빠진다() throws Exception {
		searched("두쫀쿠");
		searched("두쫀쿠", Duration.ofDays(29));
		searched("두쫀쿠", Duration.ofDays(31));

		register(" 두쫀 쿠 ", "두바이 쫀득 쿠키", "dubai-chewy-cookie").andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.query").value("두쫀쿠"))
				.andExpect(jsonPath("$.action").value("REGISTERED"))
				.andExpect(jsonPath("$.menuId").isNumber())
				.andExpect(jsonPath("$.menuName").value("두바이 쫀득 쿠키"))
				.andExpect(jsonPath("$.searchesAtDecision").value(2))
				.andExpect(jsonPath("$.decidedAt").value("2026-12-28T03:00:00Z"));

		int menuId = jdbc.queryForObject("select id from menus where slug = 'dubai-chewy-cookie'", Integer.class);
		assertThat(jdbc.queryForObject("select status from menus where id = ?", String.class, menuId))
				.isEqualTo("CANDIDATE");
		assertThat(aliases(menuId)).containsExactlyInAnyOrder("두바이쫀득쿠키", "두쫀쿠");
		unmatched().andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void 이름이_없으면_검색어를_이름으로_쓴다() throws Exception {
		decide("{\"query\":\"두쫀쿠\",\"action\":\"REGISTERED\",\"slug\":\"dujjonku\"}")
				.andExpect(status().isCreated()).andExpect(jsonPath("$.menuName").value("두쫀쿠"));

		assertThat(count("menu_terms")).isEqualTo(1);
	}

	@Test
	void 등록에_slug가_없거나_형식이_틀리면_400() throws Exception {
		decide("{\"query\":\"두쫀쿠\",\"action\":\"REGISTERED\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		register("두쫀쿠", "두쫀쿠", "Bad Slug").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		assertThat(count("menus")).isZero();
		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 등록이_실패하면_처리_기록도_남지_않는다() throws Exception {
		menu("dup", "기존", "CANDIDATE");

		register("두쫀쿠", "두바이 쿠키", "dup").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));

		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 별칭_연결() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "TRENDING");
		searched("두쫀쿠");

		onMenu("두쫀쿠", "ALIASED", menuId).andExpect(status().isCreated())
				.andExpect(jsonPath("$.menuId").value(menuId))
				.andExpect(jsonPath("$.menuName").value("두바이 쿠키"));

		assertThat(aliases(menuId)).containsExactlyInAnyOrder("두바이쿠키", "두쫀쿠");
		unmatched().andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void 이미_그_메뉴의_표기면_기록만_한다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "CANDIDATE");
		alias(menuId, "두쫀쿠");

		onMenu("두쫀쿠", "ALIASED", menuId).andExpect(status().isCreated());

		assertThat(aliases(menuId)).containsExactlyInAnyOrder("두바이쿠키", "두쫀쿠");
		assertThat(count("search_query_decisions")).isEqualTo(1);
	}

	@Test
	void 보관_메뉴에는_별칭_연결을_할_수_없다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "ARCHIVED");

		onMenu("두쫀쿠", "ALIASED", menuId).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_ALIAS_TARGET"));

		assertThat(aliases(menuId)).containsExactly("두바이쿠키");
		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 근거_추가는_내부_수요_신호를_만든다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "CANDIDATE");
		searched("두쫀쿠");
		searched("두쫀쿠");
		searched("두쫀쿠");

		onMenu("두쫀쿠", "EVIDENCE", menuId).andExpect(status().isCreated())
				.andExpect(jsonPath("$.action").value("EVIDENCE"))
				.andExpect(jsonPath("$.searchesAtDecision").value(3));

		Map<String, Object> signal = jdbc.queryForMap(
				"select signal_type, note, observed_at = ? as now from menu_signals where menu_id = ?",
				NOW.atOffset(ZoneOffset.UTC), menuId);
		assertThat(signal).containsEntry("signal_type", "INTERNAL_DEMAND")
				.containsEntry("note", "검색어 '두쫀쿠' 3회(최근 30일)")
				.containsEntry("now", true);
		unmatched().andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void 같은_날_내부_수요가_있어도_오류_없이_처리한다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "CANDIDATE");

		onMenu("두쫀쿠", "EVIDENCE", menuId).andExpect(status().isCreated());
		onMenu("두쫀득", "EVIDENCE", menuId).andExpect(status().isCreated());

		assertThat(count("menu_signals")).isEqualTo(1);
		assertThat(count("search_query_decisions")).isEqualTo(2);
	}

	@Test
	void 후보가_아닌_메뉴에는_근거를_추가할_수_없다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "TRENDING");

		onMenu("두쫀쿠", "EVIDENCE", menuId).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("NOT_A_CANDIDATE"));

		assertThat(count("menu_signals")).isZero();
		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 메뉴가_필요한데_없으면_400_없는_메뉴면_404() throws Exception {
		for (String action : List.of("ALIASED", "EVIDENCE")) {
			decide("{\"query\":\"두쫀쿠\",\"action\":\"" + action + "\"}").andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
			onMenu("두쫀쿠", action, 999).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
		}
		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 무시는_메뉴_없이_기록한다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "CANDIDATE");
		searched("두쫀쿠");

		onMenu("두쫀쿠", "DISMISSED", menuId).andExpect(status().isCreated())
				.andExpect(jsonPath("$.menuId").value(nullValue()))
				.andExpect(jsonPath("$.menuName").value(nullValue()));

		unmatched().andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void 빈_검색어는_400() throws Exception {
		dismiss("   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void NUL_문자가_든_검색어는_400() throws Exception {
		dismiss("두쫀\\u0000쿠").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		mvc.perform(admin.auth(delete(URL).param("query", "두쫀\0쿠"))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		assertThat(count("search_query_decisions")).isZero();
	}

	@Test
	void 되돌릴_검색어는_50자까지() throws Exception {
		mvc.perform(admin.auth(delete(URL).param("query", "a".repeat(50)))).andExpect(status().isNotFound());
		mvc.perform(admin.auth(delete(URL).param("query", "a".repeat(51)))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 이미_처리한_검색어는_409() throws Exception {
		dismiss("두쫀쿠").andExpect(status().isCreated());

		register("두쫀 쿠", "두바이 쿠키", "dubai-cookie").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_DECIDED"));

		assertThat(count("menus")).isZero();
	}

	@Test
	void 목록은_최근_처리_순_50개() throws Exception {
		for (int i = 0; i < 51; i++) {
			clock.set(NOW.plusSeconds(i));
			dismiss("검색" + i).andExpect(status().isCreated());
		}

		mvc.perform(admin.auth(get(URL))).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.length()").value(50))
				.andExpect(jsonPath("$[0].query").value("검색50"))
				.andExpect(jsonPath("$[1].query").value("검색49"))
				.andExpect(jsonPath("$[49].query").value("검색1"));
	}

	@Test
	void 되돌리면_기록만_지워지고_다시_목록에_나온다() throws Exception {
		searched("두쫀쿠");
		register("두쫀쿠", "두바이 쿠키", "dubai-cookie").andExpect(status().isCreated());

		mvc.perform(admin.auth(delete(URL).param("query", "두쫀 쿠"))).andExpect(status().isNoContent());

		assertThat(count("search_query_decisions")).isZero();
		assertThat(count("menus")).isEqualTo(1);
		assertThat(count("menu_terms")).isEqualTo(2);
		unmatched().andExpect(jsonPath("$[*].query", contains("두쫀쿠")));
		mvc.perform(admin.auth(delete(URL).param("query", "두쫀쿠"))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("DECISION_NOT_FOUND"));
	}

	@Test
	void 대시보드_검색어_수에서도_빠진다() throws Exception {
		menu("cream", "크림빵", "CANDIDATE");
		searched("크림");
		searched("두쫀쿠");
		dismiss("크림").andExpect(status().isCreated());

		mvc.perform(admin.auth(get("/api/admin/dashboard"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.searches.unmatched").value(1))
				.andExpect(jsonPath("$.searches.withCandidates").value(0));
	}

	@Test
	void 로그인하지_않으면_401() throws Exception {
		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
	}

	@Test
	void 후보로_등록하면_같은_글자의_블로그_단어는_병합된다() throws Exception {
		long term = discovery("두쫀쿠", "PENDING");

		register("두쫀쿠", "두바이 쿠키", "dubai-cookie").andExpect(status().isCreated());

		int menuId = jdbc.queryForObject("select id from menus", Integer.class);
		assertThat(discoveryRow(term)).containsEntry("decision", "MERGED").containsEntry("menu_id", menuId);
		assertThat(aliases(menuId)).containsExactlyInAnyOrder("두바이쿠키", "두쫀쿠");
	}

	@Test
	void 검색어와_이름이_같아도_블로그_단어는_병합된다() throws Exception {
		long term = discovery("두쫀쿠", "PENDING");

		register("두쫀쿠", "두쫀쿠", "dujjonku").andExpect(status().isCreated());

		assertThat(discoveryRow(term)).containsEntry("decision", "MERGED");
		assertThat(count("menu_terms")).isEqualTo(1);
	}

	@Test
	void 별칭_연결도_블로그_단어를_병합한다() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "STEADY");
		long term = discovery("두쫀쿠", "PENDING");

		onMenu("두쫀쿠", "ALIASED", menuId).andExpect(status().isCreated());

		assertThat(discoveryRow(term)).containsEntry("decision", "MERGED").containsEntry("menu_id", menuId);
	}

	@Test
	void 근거_추가_무시와_결정된_블로그_단어는_그대로() throws Exception {
		int menuId = menu("dubai-cookie", "두바이 쿠키", "CANDIDATE");
		long evidence = discovery("두쫀쿠", "PENDING");
		long dismissed = discovery("머랭", "PENDING");
		long decided = discovery("약과", "DISMISSED");

		onMenu("두쫀쿠", "EVIDENCE", menuId).andExpect(status().isCreated());
		dismiss("머랭").andExpect(status().isCreated());
		onMenu("약과", "ALIASED", menuId).andExpect(status().isCreated());

		assertThat(discoveryRow(evidence)).containsEntry("decision", "PENDING");
		assertThat(discoveryRow(dismissed)).containsEntry("decision", "PENDING");
		assertThat(discoveryRow(decided)).containsEntry("decision", "DISMISSED").containsEntry("menu_id", null);
	}
}
