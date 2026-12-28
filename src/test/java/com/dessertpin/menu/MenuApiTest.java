package com.dessertpin.menu;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.Signals;
import com.dessertpin.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		admin = AdminLogin.login(mvc);
	}

	ResultActions create(String body) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	int createOk(String name, String slug) throws Exception {
		String json = create("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}")
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	ResultActions changeStatus(int id, String body) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + id + "/status"))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void 로그인_없이_등록하면_401() throws Exception {
		// 세션 없이, CSRF만 있는 요청
		var csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(post("/api/admin/menus").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"가\",\"slug\":\"a\"}"))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/menus")).andExpect(status().isUnauthorized());
	}

	@Test
	void 등록하면_201이고_CANDIDATE다() throws Exception {
		create("{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.slug").value("dujjonku"))
				.andExpect(jsonPath("$.name").value("두쫀쿠"))
				.andExpect(jsonPath("$.status").value("CANDIDATE"))
				.andExpect(jsonPath("$.detectedAt").exists());
		mvc.perform(admin.auth(get("/api/admin/menus")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void 이름_앞뒤_공백은_잘라서_저장한다() throws Exception {
		create("{\"name\":\" 두쫀쿠 \",\"slug\":\"dujjonku\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("두쫀쿠"));
		create("{\"name\":\"두쫀쿠\",\"slug\":\"other\"}").andExpect(status().isConflict());
	}

	@Test
	void 빈_이름_공백뿐인_이름_잘못된_slug는_400() throws Exception {
		String[] bodies = {
				"{\"name\":\"\",\"slug\":\"a\"}",
				"{\"name\":\"   \",\"slug\":\"a\"}",
				"{\"slug\":\"a\"}",
				"{\"name\":\"가\"}",
				"{\"name\":\"가\",\"slug\":\"\"}",
				"{\"name\":\"가\",\"slug\":\"Du_jjon\"}",
				"{\"name\":\"가\",\"slug\":\"두쫀쿠\"}",
				"{\"name\":\"가\",\"slug\":\"-a\"}",
				"{\"name\":\"가\",\"slug\":\"a--b\"}",
				"{\"name\":\"" + "가".repeat(51) + "\",\"slug\":\"a\"}",
				"{\"name\":\"가\",\"slug\":\"" + "a".repeat(61) + "\"}"
		};
		for (String body : bodies) {
			create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		mvc.perform(admin.auth(get("/api/admin/menus"))).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void 같은_이름이나_slug는_409_DUPLICATE_MENU() throws Exception {
		createOk("두쫀쿠", "dujjonku");
		create("{\"name\":\"두쫀쿠\",\"slug\":\"other\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));
		create("{\"name\":\"다른\",\"slug\":\"dujjonku\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));
	}

	@Test
	void CANDIDATE는_공개_목록과_공개_단건에_없다() throws Exception {
		createOk("두쫀쿠", "dujjonku");
		mvc.perform(get("/api/public/menus")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/public/menus/dujjonku")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void TRENDING으로_바꾸면_공개_목록에_나온다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, id);
		changeStatus(id, "{\"status\":\"TRENDING\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("TRENDING"))
				.andExpect(jsonPath("$.trendingAt").exists());
		mvc.perform(get("/api/public/menus")).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].slug").value("dujjonku"))
				.andExpect(jsonPath("$[0].name").value("두쫀쿠"))
				.andExpect(jsonPath("$[0].status").value("TRENDING"));
		mvc.perform(get("/api/public/menus/dujjonku")).andExpect(status().isOk())
				.andExpect(jsonPath("$.slug").value("dujjonku"));
	}

	@Test
	void 허용되지_않는_전이는_409이고_상태가_그대로다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		changeStatus(id, "{\"status\":\"ARCHIVED\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
		changeStatus(id, "{\"status\":\"CANDIDATE\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
		mvc.perform(admin.auth(get("/api/admin/menus")))
				.andExpect(jsonPath("$[0].status").value("CANDIDATE"));
	}

	@Test
	void 없는_상태값은_400() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		changeStatus(id, "{\"status\":\"HOT\"}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		changeStatus(id, "{}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 없는_id는_404() throws Exception {
		changeStatus(999_999, "{\"status\":\"TRENDING\"}")
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void 관리자_응답은_no_store다() throws Exception {
		mvc.perform(admin.auth(get("/api/admin/menus")))
				.andExpect(header().string("Cache-Control", "private, no-store"));
		create("{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}")
				.andExpect(header().string("Cache-Control", "private, no-store"));
	}

	@Test
	void 공개_응답에_id와_발견_시각이_없다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, id);
		changeStatus(id, "{\"status\":\"TRENDING\"}").andExpect(status().isOk());
		mvc.perform(get("/api/public/menus"))
				.andExpect(jsonPath("$[0].id").doesNotExist())
				.andExpect(jsonPath("$[0].detectedAt").doesNotExist());
		mvc.perform(get("/api/public/menus/dujjonku"))
				.andExpect(jsonPath("$.id").doesNotExist())
				.andExpect(jsonPath("$.detectedAt").doesNotExist());
	}

	@Test
	void 공개_응답에_유행_시작일이_있다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, id);
		changeStatus(id, "{\"status\":\"TRENDING\"}").andExpect(status().isOk());
		jdbc.update("update menus set trending_at = '2026-12-01T03:00:00Z' where id = ?", id);
		mvc.perform(get("/api/public/menus"))
				.andExpect(jsonPath("$[0].trendingAt").value("2026-12-01T03:00:00Z"));
		mvc.perform(get("/api/public/menus/dujjonku"))
				.andExpect(jsonPath("$.trendingAt").value("2026-12-01T03:00:00Z"));
	}

	@Test
	void 유행_시작일이_없으면_trendingAt은_null이다() throws Exception {
		jdbc.update("insert into menus(slug, name, status) values ('steady-one', '꾸준', 'STEADY')");
		mvc.perform(get("/api/public/menus/steady-one")).andExpect(status().isOk())
				.andExpect(jsonPath("$.trendingAt").value(nullValue()));
	}

	void 다섯_상태를_만든다() throws Exception {
		int trending = createOk("유행", "trending-one");
		int steady = createOk("꾸준", "steady-one");
		int fading = createOk("시듦", "fading-one");
		int archived = createOk("보관", "archived-one");
		createOk("후보", "candidate-one");
		for (int id : new int[] {trending, steady, fading, archived}) {
			Signals.qualify(jdbc, id);
			changeStatus(id, "{\"status\":\"TRENDING\"}").andExpect(status().isOk());
		}
		changeStatus(steady, "{\"status\":\"STEADY\"}").andExpect(status().isOk());
		changeStatus(fading, "{\"status\":\"FADING\"}").andExpect(status().isOk());
		changeStatus(archived, "{\"status\":\"FADING\"}").andExpect(status().isOk());
		changeStatus(archived, "{\"status\":\"ARCHIVED\"}").andExpect(status().isOk());
	}

	@Test
	void status_없이_조회하면_공개_상태_셋_모두_나온다() throws Exception {
		다섯_상태를_만든다();
		mvc.perform(get("/api/public/menus")).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[?(@.slug=='trending-one')]").exists())
				.andExpect(jsonPath("$[?(@.slug=='steady-one')]").exists())
				.andExpect(jsonPath("$[?(@.slug=='fading-one')]").exists());
	}

	@Test
	void status_TRENDING이면_유행_메뉴만_나온다() throws Exception {
		다섯_상태를_만든다();
		mvc.perform(get("/api/public/menus").param("status", "TRENDING")).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].slug").value("trending-one"));
	}

	@Test
	void status_FADING이면_시드는_메뉴만_나온다() throws Exception {
		다섯_상태를_만든다();
		mvc.perform(get("/api/public/menus").param("status", "FADING")).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].slug").value("fading-one"));
	}

	@Test
	void 공개_목록_상태가_아닌_status는_400이다() throws Exception {
		다섯_상태를_만든다();
		for (String value : new String[] {"CANDIDATE", "ARCHIVED", "HOT", "trending", ""}) {
			mvc.perform(get("/api/public/menus").param("status", value))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
	}

	@Test
	void 목록과_상세의_근거_현황은_후보에만_있다() throws Exception {
		int candidate = createOk("후보메뉴", "hubo");
		int trending = createOk("유행메뉴", "trend");
		Signals.qualify(jdbc, trending);
		changeStatus(trending, "{\"status\":\"TRENDING\"}").andExpect(status().isOk());
		jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, observed_at) "
				+ "values (?, 'SUPPLY', 'cafe.a', now())", candidate);
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())",
				candidate);

		mvc.perform(admin.auth(get("/api/admin/menus")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(trending))
				.andExpect(jsonPath("$[0].progress").value(nullValue()))
				.andExpect(jsonPath("$[1].progress.types[*].type",
						contains("SUPPLY", "EXTERNAL_DEMAND", "INTERNAL_DEMAND", "OBSERVATION")))
				.andExpect(jsonPath("$[1].progress.types[0].counted").value(1))
				.andExpect(jsonPath("$[1].progress.types[0].required").value(2))
				.andExpect(jsonPath("$[1].progress.types[0].qualified").value(false))
				.andExpect(jsonPath("$[1].progress.types[0].earliestExpiry").isString())
				.andExpect(jsonPath("$[1].progress.types[2].earliestExpiry").value(nullValue()))
				.andExpect(jsonPath("$[1].progress.typesNeeded").value(1))
				.andExpect(jsonPath("$[1].progress.promotable").value(false));

		mvc.perform(admin.auth(get("/api/admin/menus/" + candidate)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.progress.types.length()").value(4))
				.andExpect(jsonPath("$.progress.types[1].qualified").value(true))
				.andExpect(jsonPath("$.progress.typesNeeded").value(1));
		mvc.perform(admin.auth(get("/api/admin/menus/" + trending)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.progress").value(nullValue()));
	}

	@Test
	void 상세의_발견_경로는_이_메뉴의_검색어와_블로그_단어를_오래된_순으로_준다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		int other = createOk("버터떡", "butter");
		searchDecision("두바이쫀득쿠키", "ALIASED", id, 3, "2026-12-02T00:00:00Z");
		searchDecision("쫀득쿠키", "REGISTERED", id, 7, "2026-12-01T00:00:00Z");
		searchDecision("버터모찌", "ALIASED", other, 2, "2026-11-01T00:00:00Z");
		searchDecision("광고", "DISMISSED", null, 1, "2026-11-01T00:00:00Z");
		long merged = discoveryTerm("두쫀쿠키", "MERGED", id, "2026-11-20");
		discoveryTerm("두쫀", "REGISTERED", id, "2026-11-10");
		discoveryTerm("버터떡빵", "MERGED", other, "2026-11-01");
		discoveryTerm("대기", "PENDING", null, "2026-11-01");
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values "
				+ "(?, '2026-11-20', 4), (?, '2026-11-21', 5)", merged, merged);

		mvc.perform(admin.auth(get("/api/admin/menus/" + id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.origins.searches[*].query", contains("쫀득쿠키", "두바이쫀득쿠키")))
				.andExpect(jsonPath("$.origins.searches[0].action").value("REGISTERED"))
				.andExpect(jsonPath("$.origins.searches[0].decidedAt").value("2026-12-01T00:00:00Z"))
				.andExpect(jsonPath("$.origins.searches[0].searchesAtDecision").value(7))
				.andExpect(jsonPath("$.origins.discoveries[*].term", contains("두쫀", "두쫀쿠키")))
				.andExpect(jsonPath("$.origins.discoveries[0].postCount").value(0))
				.andExpect(jsonPath("$.origins.discoveries[1].decision").value("MERGED"))
				.andExpect(jsonPath("$.origins.discoveries[1].firstSeenDate").value("2026-11-20"))
				.andExpect(jsonPath("$.origins.discoveries[1].postCount").value(9));
	}

	@Test
	void 발견_경로가_없으면_빈_배열이다() throws Exception {
		int id = createOk("두쫀쿠", "dujjonku");
		mvc.perform(admin.auth(get("/api/admin/menus/" + id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.origins.searches").isArray())
				.andExpect(jsonPath("$.origins.searches").isEmpty())
				.andExpect(jsonPath("$.origins.discoveries").isArray())
				.andExpect(jsonPath("$.origins.discoveries").isEmpty());
	}

	private void searchDecision(String query, String action, Integer menuId, int searches, String decidedAt) {
		jdbc.update("insert into search_query_decisions(query_normalized, action, menu_id, searches_at_decision, "
				+ "decided_at) values (?, ?, ?, ?, ?::timestamptz)", query, action, menuId, searches, decidedAt);
	}

	private long discoveryTerm(String term, String decision, Integer menuId, String firstSeenDate) {
		return jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, decision, menu_id) "
				+ "values (?, ?::date, ?, ?) returning id", Long.class, term, firstSeenDate, decision, menuId);
	}
}
