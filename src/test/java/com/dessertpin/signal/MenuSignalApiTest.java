package com.dessertpin.signal;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuSignalApiTest extends IntegrationTest {

	static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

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
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	int menu(String name, String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}")).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	ResultActions addSignal(int menuId, String body) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/menus/" + menuId + "/signals"))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	long addOk(int menuId, String body) throws Exception {
		String json = addSignal(menuId, body).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.id")).longValue();
	}

	ResultActions detail(int id) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + id)));
	}

	String firstSignalAt(int id) {
		return jdbc.queryForObject("select first_signal_at::text from menus where id = ?", String.class, id);
	}

	@Test
	void 신호를_기록하고_상세에서_본다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"evidenceUrl\":\"https://example.com/a\","
				+ "\"note\":\"검색량 증가\",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.signalType").value("EXTERNAL_DEMAND"))
				.andExpect(jsonPath("$.evidenceUrl").value("https://example.com/a"))
				.andExpect(jsonPath("$.note").value("검색량 증가"));
		addOk(id, "{\"signalType\":\"INTERNAL_DEMAND\",\"observedAt\":\"2026-12-15T00:00:00Z\"}");
		addOk(id, "{\"signalType\":\"SUPPLY\",\"sourceKey\":\"cafe.a\",\"observedAt\":\"2026-12-01T00:00:00Z\"}");
		detail(id).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.slug").value("dujjonku"))
				.andExpect(jsonPath("$.status").value("CANDIDATE"))
				.andExpect(jsonPath("$.terms.length()").value(1))
				.andExpect(jsonPath("$.signals.length()").value(3))
				.andExpect(jsonPath("$.signals[0].signalType").value("INTERNAL_DEMAND"))
				.andExpect(jsonPath("$.signals[1].signalType").value("EXTERNAL_DEMAND"))
				.andExpect(jsonPath("$.signals[2].signalType").value("SUPPLY"));
	}

	@Test
	void 오프셋이_붙은_시각도_받아_같은_순간으로_저장한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-10T09:00:00+09:00\"}")
				.andExpect(status().isCreated());
		assertThat(jdbc.queryForObject("select observed_at from menu_signals where menu_id = ?",
				java.sql.Timestamp.class, id).toInstant()).isEqualTo(Instant.parse("2026-12-10T00:00:00Z"));
	}

	@Test
	void 없는_메뉴의_상세와_신호_추가는_404() throws Exception {
		detail(999).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
		addSignal(999, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void 공급_신호는_출처가_없으면_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		for (String type : new String[] {"SUPPLY", "OBSERVATION"}) {
			addSignal(id, "{\"signalType\":\"" + type + "\",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
			addSignal(id, "{\"signalType\":\"" + type + "\",\"sourceKey\":\"   \",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		assertThat(jdbc.queryForObject("select count(*) from menu_signals", Integer.class)).isZero();
	}

	@Test
	void 출처는_공백과_대소문자를_정리해_저장한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addSignal(id, "{\"signalType\":\"SUPPLY\",\"sourceKey\":\" Cafe.A \",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
				.andExpect(status().isCreated()).andExpect(jsonPath("$.sourceKey").value("cafe.a"));
		assertThat(jdbc.queryForObject("select source_key from menu_signals", String.class)).isEqualTo("cafe.a");
		// 다시 다른 표기로 넣으면 같은 근거라 저장하지 않는다
		assertDuplicate(addSignal(id, signal("SUPPLY", "CAFE.a", null, "2026-12-11T00:00:00Z")));
		detail(id).andExpect(jsonPath("$.qualifiedSignalTypes.length()").value(0));
	}

	@Test
	void 미래_시각의_신호는_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-21T00:00:01Z\"}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-21T00:00:00Z\"}")
				.andExpect(status().isCreated());
	}

	@Test
	void 근거_링크가_http가_아니면_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		for (String url : new String[] {"javascript:alert(1)", "ftp://example.com", "example.com"}) {
			addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"evidenceUrl\":\"" + url
					+ "\",\"observedAt\":\"2026-12-10T00:00:00Z\"}")
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"evidenceUrl\":\"http://example.com\","
				+ "\"observedAt\":\"2026-12-10T00:00:00Z\"}").andExpect(status().isCreated());
	}

	@Test
	void 메모는_500자까지만_허용한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"note\":\"" + "가".repeat(501)
				+ "\",\"observedAt\":\"2026-12-10T00:00:00Z\"}").andExpect(status().isBadRequest());
		addSignal(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"note\":\"" + "가".repeat(500)
				+ "\",\"observedAt\":\"2026-12-10T00:00:00Z\"}").andExpect(status().isCreated());
	}

	@Test
	void 신호를_추가하면_첫_신호_시각이_가장_이른_값이_된다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		assertThat(firstSignalAt(id)).isNull();
		addOk(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-10T00:00:00Z\"}");
		detail(id).andExpect(jsonPath("$.firstSignalAt").value("2026-12-10T00:00:00Z"));
		addOk(id, "{\"signalType\":\"INTERNAL_DEMAND\",\"observedAt\":\"2026-12-15T00:00:00Z\"}");
		detail(id).andExpect(jsonPath("$.firstSignalAt").value("2026-12-10T00:00:00Z"));
		addOk(id, "{\"signalType\":\"INTERNAL_DEMAND\",\"observedAt\":\"2026-12-05T00:00:00Z\"}");
		detail(id).andExpect(jsonPath("$.firstSignalAt").value("2026-12-05T00:00:00Z"));
	}

	@Test
	void 신호를_지우면_첫_신호_시각을_다시_계산한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		long early = addOk(id, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-05T00:00:00Z\"}");
		long late = addOk(id, "{\"signalType\":\"INTERNAL_DEMAND\",\"observedAt\":\"2026-12-15T00:00:00Z\"}");
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/signals/" + early)))
				.andExpect(status().isNoContent());
		detail(id).andExpect(jsonPath("$.firstSignalAt").value("2026-12-15T00:00:00Z"));
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/signals/" + late)))
				.andExpect(status().isNoContent());
		detail(id).andExpect(jsonPath("$.firstSignalAt").doesNotExist());
		assertThat(firstSignalAt(id)).isNull();
	}

	@Test
	void 다른_메뉴의_신호_id로는_지울_수_없다() throws Exception {
		int a = menu("가", "a");
		int b = menu("나", "b");
		long signal = addOk(a, "{\"signalType\":\"EXTERNAL_DEMAND\",\"observedAt\":\"2026-12-05T00:00:00Z\"}");
		mvc.perform(admin.auth(delete("/api/admin/menus/" + b + "/signals/" + signal)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SIGNAL_NOT_FOUND"));
		mvc.perform(admin.auth(delete("/api/admin/menus/" + a + "/signals/999999")))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SIGNAL_NOT_FOUND"));
		assertThat(jdbc.queryForObject("select count(*) from menu_signals", Integer.class)).isEqualTo(1);
	}

	long insert(int menuId, String type, String sourceKey, String observedAt) {
		return jdbc.queryForObject("insert into menu_signals (menu_id, signal_type, source_key, observed_at)"
				+ " values (?, ?, ?, ?::timestamptz) returning id", Long.class, menuId, type, sourceKey, observedAt);
	}

	@Test
	void 상세의_신호마다_판정과_만료_시각이_나온다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		long original = insert(id, "SUPPLY", "store:a", "2026-12-19T00:00:00Z");
		long duplicate = insert(id, "SUPPLY", "store:a", "2026-12-20T00:00:00Z");
		long expired = insert(id, "OBSERVATION", "cafe.a", "2026-11-11T00:00:00Z");
		long demand = insert(id, "EXTERNAL_DEMAND", null, "2026-12-21T00:00:00Z");
		detail(id).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.signals[0].id").value(demand))
				.andExpect(jsonPath("$.signals[0].standing").value("COUNTED"))
				.andExpect(jsonPath("$.signals[0].expiresAt").value("2026-12-28T00:00:00Z"))
				.andExpect(jsonPath("$.signals[0].duplicateOfId").value(nullValue()))
				.andExpect(jsonPath("$.signals[1].id").value(duplicate))
				.andExpect(jsonPath("$.signals[1].standing").value("DUPLICATE"))
				.andExpect(jsonPath("$.signals[1].expiresAt").value(nullValue()))
				.andExpect(jsonPath("$.signals[1].duplicateOfId").value(original))
				.andExpect(jsonPath("$.signals[2].id").value(original))
				.andExpect(jsonPath("$.signals[2].standing").value("COUNTED"))
				.andExpect(jsonPath("$.signals[2].expiresAt").value("2027-01-03T00:00:00Z"))
				.andExpect(jsonPath("$.signals[3].id").value(expired))
				.andExpect(jsonPath("$.signals[3].standing").value("EXPIRED"))
				.andExpect(jsonPath("$.signals[3].expiresAt").value("2026-11-18T00:00:00Z"))
				.andExpect(jsonPath("$.qualifiedSignalTypes.length()").value(1))
				.andExpect(jsonPath("$.qualifiedSignalTypes[0]").value("EXTERNAL_DEMAND"))
				.andExpect(jsonPath("$.promotable").value(false));
	}

	@Test
	void 상세에_인정된_신호_종류와_승격_가능_여부가_나온다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		detail(id).andExpect(jsonPath("$.qualifiedSignalTypes.length()").value(0))
				.andExpect(jsonPath("$.promotable").value(false));
		addOk(id, "{\"signalType\":\"INTERNAL_DEMAND\",\"observedAt\":\"2026-12-18T00:00:00Z\"}");
		detail(id).andExpect(jsonPath("$.qualifiedSignalTypes[0]").value("INTERNAL_DEMAND"))
				.andExpect(jsonPath("$.promotable").value(false));
		addOk(id, "{\"signalType\":\"SUPPLY\",\"sourceKey\":\"a\",\"observedAt\":\"2026-12-18T00:00:00Z\"}");
		addOk(id, "{\"signalType\":\"SUPPLY\",\"sourceKey\":\"b\",\"observedAt\":\"2026-12-18T00:00:00Z\"}");
		detail(id).andExpect(jsonPath("$.qualifiedSignalTypes.length()").value(2))
				.andExpect(jsonPath("$.qualifiedSignalTypes[0]").value("SUPPLY"))
				.andExpect(jsonPath("$.qualifiedSignalTypes[1]").value("INTERNAL_DEMAND"))
				.andExpect(jsonPath("$.promotable").value(true));
	}

	static String signal(String type, String sourceKey, String evidenceUrl, String observedAt) {
		return "{\"signalType\":\"" + type + "\""
				+ (sourceKey == null ? "" : ",\"sourceKey\":\"" + sourceKey + "\"")
				+ (evidenceUrl == null ? "" : ",\"evidenceUrl\":\"" + evidenceUrl + "\"")
				+ ",\"observedAt\":\"" + observedAt + "\"}";
	}

	void assertDuplicate(ResultActions result) throws Exception {
		result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_SIGNAL"));
	}

	int signalCount() {
		return jdbc.queryForObject("select count(*) from menu_signals", Integer.class);
	}

	@Test
	void 같은_출처를_다시_저장하면_409이고_겹친_신호를_알려준다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		// 2026-12-09T15:00Z는 한국 날짜로 12-10이다.
		long first = addOk(id, signal("SUPPLY", "store:a", null, "2026-12-09T15:00:00Z"));
		ResultActions again = addSignal(id, signal("SUPPLY", " Store:A ", null, "2026-12-11T00:00:00Z"));
		assertDuplicate(again);
		again.andExpect(jsonPath("$.message")
				.value("이미 같은 근거가 기록되어 있습니다(신호 #" + first + ", 공급, 2026-12-10)"));
		assertThat(signalCount()).isEqualTo(1);
	}

	@Test
	void 같은_게시물의_다른_표기는_409() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, signal("SUPPLY", "cafe_a", "https://www.instagram.com/p/AbC123/?igsh=xyz", "2026-12-10T00:00:00Z"));
		assertDuplicate(addSignal(id,
				signal("SUPPLY", "@cafe_b", "https://instagram.com/reel/AbC123", "2026-12-11T00:00:00Z")));
		assertThat(signalCount()).isEqualTo(1);
	}

	@Test
	void 종류가_달라도_같은_출처는_409() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, signal("OBSERVATION", "cafe_a", null, "2026-12-10T00:00:00Z"));
		assertDuplicate(addSignal(id, signal("SUPPLY", "cafe_a", null, "2026-12-11T00:00:00Z")));
		assertThat(signalCount()).isEqualTo(1);
	}

	@Test
	void 수요_신호는_같은_날짜와_출처면_409이고_날짜가_다르면_저장한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, signal("EXTERNAL_DEMAND", "google", null, "2026-12-10T00:00:00Z"));
		assertDuplicate(addSignal(id, signal("EXTERNAL_DEMAND", "google", null, "2026-12-10T01:00:00Z")));
		addOk(id, signal("EXTERNAL_DEMAND", "google", null, "2026-12-11T00:00:00Z"));
		assertThat(signalCount()).isEqualTo(2);
	}

	@Test
	void 만료된_신호와_같은_근거도_409() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, signal("SUPPLY", "store:a", null, "2026-10-21T00:00:00Z")); // 61일 전
		assertDuplicate(addSignal(id, signal("SUPPLY", "store:a", null, "2026-12-20T00:00:00Z")));
		assertThat(signalCount()).isEqualTo(1);
	}

	@Test
	void 겹치는_신호를_지우면_같은_근거를_다시_저장할_수_있다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		String body = signal("SUPPLY", "store:a", null, "2026-12-10T00:00:00Z");
		long first = addOk(id, body);
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/signals/" + first)))
				.andExpect(status().isNoContent());
		addOk(id, body);
		assertThat(signalCount()).isEqualTo(1);
	}

	@Test
	void 다른_메뉴에는_같은_근거를_저장할_수_있다() throws Exception {
		int a = menu("가", "a");
		int b = menu("나", "b");
		String body = signal("SUPPLY", "store:a", null, "2026-12-10T00:00:00Z");
		addOk(a, body);
		addOk(b, body);
		assertThat(signalCount()).isEqualTo(2);
	}
}
