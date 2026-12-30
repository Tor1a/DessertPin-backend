package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SurveyApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	ResultActions submit(UUID storeId, UUID sessionId, String entries) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/stores/" + storeId + "/checks"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + sessionId + "\",\"entries\":[" + entries + "]}"));
	}

	static String visit(int menuId) {
		return "{\"menuId\":" + menuId + ",\"result\":\"FOUND\",\"sourceType\":\"VISIT\"}";
	}

	static String plain(int menuId, String result) {
		return "{\"menuId\":" + menuId + ",\"result\":\"" + result + "\"}";
	}

	ResultActions survey(String query) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/survey" + query)));
	}

	@Test
	void 로그인_없이는_401() throws Exception {
		mvc.perform(get("/api/admin/survey")).andExpect(status().isUnauthorized());
	}

	@Test
	void CSRF_헤더_없는_저장은_403() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		mvc.perform(post("/api/admin/stores/" + store + "/checks").session(admin.session())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"entries\":[" + visit(menu) + "]}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void 조사_표에_체인_지점도_나온다() throws Exception {
		UUID chain = SurveyFixtures.store(jdbc, "CHAIN", "ACTIVE");
		survey("").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(chain.toString()));
	}

	@Test
	void 조사_표는_개인_매장만_보여준다_편의점과_미분류는_뺀다() throws Exception {
		UUID indie = SurveyFixtures.independentStore(jdbc);
		SurveyFixtures.store(jdbc, "UNKNOWN", "ACTIVE");
		SurveyFixtures.store(jdbc, "INDEPENDENT", "CLOSED");
		SurveyFixtures.store(jdbc, "CONVENIENCE", "ACTIVE");
		survey("").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(indie.toString()))
				.andExpect(jsonPath("$.stores[0].checkTier").value("WEEKLY"))
				.andExpect(jsonPath("$.stores[0].lastCheckedAt").value(Matchers.nullValue()))
				.andExpect(jsonPath("$.stores[0].dueAt").value(Matchers.nullValue()))
				.andExpect(jsonPath("$.stores[0].results").isMap())
				.andExpect(jsonPath("$.stores[0].results").isEmpty())
				.andExpect(jsonPath("$.stores[0].listings").isArray())
				.andExpect(jsonPath("$.stores[0].listings").isEmpty());
	}

	@Test
	void 보관된_메뉴는_열에서_빠진다() throws Exception {
		int a = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		int b = SurveyFixtures.menu(jdbc, "b", "STEADY");
		SurveyFixtures.menu(jdbc, "c", "ARCHIVED");
		survey("").andExpect(jsonPath("$.menus.length()").value(2))
				.andExpect(jsonPath("$.menus[0].id").value(a))
				.andExpect(jsonPath("$.menus[0].status").value("TRENDING"))
				.andExpect(jsonPath("$.menus[0].name").value("a-이름"))
				.andExpect(jsonPath("$.menus[1].id").value(b));
	}

	@Test
	void 미조사_매장이_먼저_나오고_그다음은_조사가_급한_순이다() throws Exception {
		Instant base = Instant.parse("2026-12-20T03:00:00Z");
		UUID weekly = SurveyFixtures.independentStore(jdbc);
		UUID frequent = SurveyFixtures.independentStore(jdbc);
		UUID unchecked = SurveyFixtures.independentStore(jdbc);
		jdbc.update("update stores set check_tier='FREQUENT' where id=?", frequent);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		// 시계로 두 매장을 서로 다른 시각에 조사한다: WEEKLY 8일 전, FREQUENT 1일 전.
		clock.set(base.minus(Duration.ofDays(8)));
		submit(weekly, UUID.randomUUID(), plain(menu, "NOT_FOUND")).andExpect(status().isOk());
		clock.set(base.minus(Duration.ofDays(1)));
		submit(frequent, UUID.randomUUID(), plain(menu, "NOT_FOUND")).andExpect(status().isOk());
		clock.set(base);

		survey("").andExpect(jsonPath("$.stores.length()").value(3))
				.andExpect(jsonPath("$.stores[0].id").value(unchecked.toString()))
				.andExpect(jsonPath("$.stores[1].id").value(weekly.toString()))
				.andExpect(jsonPath("$.stores[2].id").value(frequent.toString()))
				.andExpect(jsonPath("$.stores[1].dueAt").value("2026-12-19T03:00:00Z"))
				.andExpect(jsonPath("$.stores[2].dueAt").value("2026-12-21T15:00:00Z"));
	}

	@Test
	void 저장한_결과가_조사_표에_나온다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk())
				.andExpect(jsonPath("$.alreadyRecorded").value(false))
				.andExpect(jsonPath("$.recorded").value(1));
		survey("").andExpect(jsonPath("$.stores[0].results['" + menu + "'].result").value("FOUND"))
				.andExpect(jsonPath("$.stores[0].results['" + menu + "'].checkedAt").isString())
				.andExpect(jsonPath("$.stores[0].lastCheckedAt").isString())
				.andExpect(jsonPath("$.stores[0].dueAt").isString())
				.andExpect(jsonPath("$.stores[0].listings.length()").value(1))
				.andExpect(jsonPath("$.stores[0].listings[0].menuId").value(menu))
				.andExpect(jsonPath("$.stores[0].listings[0].active").value(true))
				.andExpect(jsonPath("$.stores[0].listings[0].hiddenReason").value(Matchers.nullValue()))
				.andExpect(jsonPath("$.stores[0].listings[0].lastVerifiedAt").isString());
	}

	@Test
	void 조사_표의_판매처에_구매_방식과_판매_조건이_나온다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int a = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		int b = SurveyFixtures.menu(jdbc, "b", "TRENDING");
		submit(store, UUID.randomUUID(), "{\"menuId\":" + a
				+ ",\"result\":\"FOUND\",\"sourceType\":\"VISIT\",\"purchaseMode\":\"RESERVATION\","
				+ "\"saleNote\":\" 금·토만 \"}," + visit(b)).andExpect(status().isOk());
		survey("").andExpect(jsonPath("$.stores[0].listings[?(@.menuId==" + a + ")].purchaseMode")
				.value(Matchers.contains("RESERVATION")))
				.andExpect(jsonPath("$.stores[0].listings[?(@.menuId==" + a + ")].saleNote")
						.value(Matchers.contains("금·토만")))
				.andExpect(jsonPath("$.stores[0].listings[?(@.menuId==" + b + ")].purchaseMode")
						.value(Matchers.contains("UNKNOWN")))
				.andExpect(jsonPath("$.stores[0].listings[?(@.menuId==" + b + ")].saleNote")
						.value(Matchers.contains(Matchers.nullValue())));
	}

	@Test
	void 가장_최근_조사만_보여준다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		clock.set(Instant.parse("2026-12-20T00:00:00Z"));
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk());
		clock.advance(Duration.ofHours(1));
		submit(store, UUID.randomUUID(), plain(menu, "NOT_FOUND")).andExpect(status().isOk());
		survey("").andExpect(jsonPath("$.stores[0].results['" + menu + "'].result").value("NOT_FOUND"))
				.andExpect(jsonPath("$.stores[0].results['" + menu + "'].checkedAt").value("2026-12-20T01:00:00Z"));
	}

	@Test
	void 화면이_보내는_한국_자정_게시일을_그대로_저장한다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		clock.set(Instant.parse("2026-12-21T03:00:00Z"));
		String entry = "{\"menuId\":" + menu + ",\"result\":\"FOUND\",\"sourceType\":\"PUBLIC_POST\","
				+ "\"sourceUrl\":\"https://x.com/p/1\",\"sourcePublishedAt\":\"2026-11-21T00:00:00+09:00\"}";
		submit(store, UUID.randomUUID(), entry).andExpect(status().isOk());
		Instant stored = jdbc.queryForObject("select source_published_at from store_menus where store_id = ?",
				Instant.class, store);
		assertThat(stored).isEqualTo(Instant.parse("2026-11-20T15:00:00Z"));
	}

	@Test
	void 같은_조사를_다시_보내면_alreadyRecorded가_true다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		UUID session = UUID.randomUUID();
		submit(store, session, visit(menu)).andExpect(status().isOk());
		submit(store, session, visit(menu)).andExpect(status().isOk())
				.andExpect(jsonPath("$.alreadyRecorded").value(true))
				.andExpect(jsonPath("$.recorded").value(0));
		assertThat(SurveyFixtures.count(jdbc, "menu_checks")).isEqualTo(1);
	}

	@Test
	void 다른_매장에서_쓴_조사_번호는_409() throws Exception {
		UUID a = SurveyFixtures.independentStore(jdbc);
		UUID b = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		UUID session = UUID.randomUUID();
		submit(a, session, visit(menu)).andExpect(status().isOk());
		submit(b, session, visit(menu)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CHECK_SESSION_CONFLICT"));
	}

	@Test
	void 항목이_없으면_400() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		submit(store, UUID.randomUUID(), "").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 항목이_50개를_넘거나_필수값이_없으면_400() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		List<String> many = new ArrayList<>();
		for (int i = 0; i < 51; i++) {
			many.add(plain(menu + i, "NOT_FOUND"));
		}
		submit(store, UUID.randomUUID(), String.join(",", many)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		submit(store, UUID.randomUUID(), "{\"menuId\":" + menu + "}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		mvc.perform(admin.auth(post("/api/admin/stores/" + store + "/checks")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"entries\":[" + plain(menu, "NOT_FOUND") + "]}")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		assertThat(SurveyFixtures.count(jdbc, "menu_checks")).isZero();
	}

	@Test
	void 근거가_없으면_400_EVIDENCE_REQUIRED() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		submit(store, UUID.randomUUID(), plain(menu, "FOUND")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("EVIDENCE_REQUIRED"));
		assertThat(SurveyFixtures.count(jdbc, "menu_checks")).isZero();
	}

	@Test
	void 오래된_근거는_409_EVIDENCE_TOO_OLD() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		Instant now = Instant.parse("2026-12-21T03:00:00Z");
		clock.set(now);
		String old = "{\"menuId\":" + menu + ",\"result\":\"FOUND\",\"sourceType\":\"PUBLIC_POST\","
				+ "\"sourceUrl\":\"https://example.com/p/1\",\"sourcePublishedAt\":\"" + now.minus(Duration.ofDays(31))
				+ "\"}";
		submit(store, UUID.randomUUID(), old).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("EVIDENCE_TOO_OLD"));
	}

	@Test
	void 조사할_수_없는_매장과_메뉴는_409() throws Exception {
		UUID unknown = SurveyFixtures.store(jdbc, "UNKNOWN", "ACTIVE");
		UUID store = SurveyFixtures.independentStore(jdbc);
		int archived = SurveyFixtures.menu(jdbc, "z", "ARCHIVED");
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		submit(unknown, UUID.randomUUID(), visit(menu)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("STORE_NOT_SURVEYABLE"));
		submit(store, UUID.randomUUID(), visit(archived)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MENU_NOT_TRACKED"));
		submit(UUID.randomUUID(), UUID.randomUUID(), visit(menu)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
	}

	@Test
	void 상권으로_거른다() throws Exception {
		int area = jdbc.queryForObject("insert into areas(slug, name, center_lat, center_lng) "
				+ "values ('x','x',37.5,126.8) returning id", Integer.class);
		UUID in = SurveyFixtures.independentStore(jdbc);
		SurveyFixtures.independentStore(jdbc);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", in, area);
		survey("?areaId=" + area).andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].id").value(in.toString()));
		survey("?areaId=9999").andExpect(status().isOk()).andExpect(jsonPath("$.stores").isEmpty());
		survey("?areaId=abc").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 판매처를_내리고_다시_올린다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk());
		UUID id = jdbc.queryForObject("select id from store_menus", UUID.class);

		mvc.perform(admin.auth(patch("/api/admin/store-menus/" + id + "/hidden"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":true}"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.storeId").value(store.toString()))
				.andExpect(jsonPath("$.menuId").value(menu))
				.andExpect(jsonPath("$.active").value(true))
				.andExpect(jsonPath("$.hiddenReason").value("ADMIN"))
				.andExpect(jsonPath("$.lastVerifiedAt").isString());
		mvc.perform(admin.auth(patch("/api/admin/store-menus/" + id + "/hidden"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":false}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hiddenReason").value(Matchers.nullValue()));
	}

	@Test
	void 없는_판매처는_404_이고_hidden이_없으면_400() throws Exception {
		mvc.perform(admin.auth(patch("/api/admin/store-menus/" + UUID.randomUUID() + "/hidden"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":true}"))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("STORE_MENU_NOT_FOUND"));
		mvc.perform(admin.auth(patch("/api/admin/store-menus/" + UUID.randomUUID() + "/hidden"))
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 응답에_no_store_헤더가_있다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		survey("").andExpect(header().string("Cache-Control", "private, no-store"));
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(header().string("Cache-Control", "private, no-store"));
	}

	@Test
	void 이름이_있는_판매처_행은_listings에_나오지_않는다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		jdbc.update("""
			insert into store_menus(store_id, menu_id, display_name, source_type)
			values (?, ?, '별칭', 'VISIT')
			""", store, menu);
		survey("").andExpect(jsonPath("$.stores[0].listings").isEmpty());
	}

	@Test
	void 경합_제약의_실제_이름이_코드의_상수와_같다() {
		assertThat(jdbc.queryForList("""
			select conname from pg_constraint
			where conrelid = 'menu_checks'::regclass and contype = 'u'
			""", String.class)).contains(AdminSurveyController.SESSION_MENU_UNIQUE);
		assertThat(jdbc.queryForObject(
				"select count(*) from pg_indexes where indexname = ?", Integer.class,
				AdminSurveyController.DEFAULT_ROW_UNIQUE)).isEqualTo(1);
	}

	@Test
	void surveyRowShowsLastPartialCheckedAt() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int a = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		SurveyFixtures.menu(jdbc, "b", "TRENDING");
		survey("").andExpect(jsonPath("$.stores[0].lastPartialCheckedAt").value(Matchers.nullValue()));
		clock.set(Instant.parse("2026-12-20T03:00:00Z"));

		submit(store, UUID.randomUUID(), visit(a)).andExpect(status().isOk())
				.andExpect(jsonPath("$.fullSurvey").value(false));

		survey("").andExpect(jsonPath("$.stores[0].lastPartialCheckedAt").value("2026-12-20T03:00:00Z"))
				.andExpect(jsonPath("$.stores[0].lastCheckedAt").value(Matchers.nullValue()))
				.andExpect(jsonPath("$.stores[0].dueAt").value(Matchers.nullValue()));
	}

	@Test
	void 사람_조사로_확인하면_등재_확인_되살림_모두_수동_확인이_된다() throws Exception {
		UUID store = SurveyFixtures.independentStore(jdbc);
		int menu = SurveyFixtures.menu(jdbc, "a", "TRENDING");
		String stale = "update store_menus set verified_by = 'AUTO', auto_miss_count = 2, auto_hidden_at = now()";

		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk());
		수동_확인_상태다();

		jdbc.update(stale);
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk());
		수동_확인_상태다();

		submit(store, UUID.randomUUID(), plain(menu, "ENDED")).andExpect(status().isOk());
		jdbc.update(stale);
		submit(store, UUID.randomUUID(), visit(menu)).andExpect(status().isOk());
		수동_확인_상태다();
	}

	private void 수동_확인_상태다() {
		assertThat(jdbc.queryForMap("select verified_by, auto_miss_count, auto_hidden_at from store_menus"))
				.containsEntry("verified_by", "MANUAL")
				.containsEntry("auto_miss_count", 0)
				.containsEntry("auto_hidden_at", null);
	}
}
