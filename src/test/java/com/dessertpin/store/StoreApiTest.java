package com.dessertpin.store;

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
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class StoreApiTest extends IntegrationTest {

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

	static String storeJson(String extra) {
		return "{\"name\":\"가게\",\"address\":\"서울 양천구\",\"lat\":37.52,\"lng\":126.84" + extra + "}";
	}

	ResultActions createStore(String body) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/stores")).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	String createStoreOk(String body) throws Exception {
		String json = createStore(body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.id");
	}

	int createArea(String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/areas")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"slug\":\"" + slug + "\",\"name\":\"" + slug + "\",\"centerLat\":37.5,\"centerLng\":126.8}"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.id");
	}

	ResultActions patchStore(String id, String body) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/stores/" + id)).contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	@Test
	void 매장을_등록하면_미확인_유형과_비공개로_들어간다() throws Exception {
		createStore(storeJson("")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isString())
				.andExpect(jsonPath("$.name").value("가게"))
				.andExpect(jsonPath("$.storeType").value("UNKNOWN"))
				.andExpect(jsonPath("$.checkTier").value("WEEKLY"))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.published").value(false))
				.andExpect(jsonPath("$.lastCheckedAt").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.areaIds.length()").value(0));
		mvc.perform(admin.auth(get("/api/admin/stores"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void 목록은_최근_등록_순이다() throws Exception {
		createStoreOk(storeJson("").replace("가게", "먼저"));
		createStoreOk(storeJson("").replace("가게", "나중"));
		mvc.perform(admin.auth(get("/api/admin/stores")))
				.andExpect(jsonPath("$[0].name").value("나중"))
				.andExpect(jsonPath("$[1].name").value("먼저"));
	}

	@Test
	void 상권을_함께_지정한다() throws Exception {
		int a = createArea("sinjung");
		int b = createArea("mokdong");
		createStore(storeJson(",\"areaIds\":[" + a + "," + b + "]")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.areaIds.length()").value(2))
				.andExpect(jsonPath("$.areaIds[0]").value(a))
				.andExpect(jsonPath("$.areaIds[1]").value(b));
		mvc.perform(admin.auth(get("/api/admin/stores")))
				.andExpect(jsonPath("$[0].areaIds.length()").value(2));
	}

	@Test
	void 없는_상권을_지정하면_400() throws Exception {
		createStore(storeJson(",\"areaIds\":[999]")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		String id = createStoreOk(storeJson(""));
		patchStore(id, "{\"areaIds\":[999]}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		assertThat(jdbc.queryForObject("select count(*) from stores", Integer.class)).isEqualTo(1);
	}

	@Test
	void 인스타_계정의_골뱅이를_뗀다() throws Exception {
		createStore(storeJson(",\"instagramHandle\":\"@cafe.a\"")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.instagramHandle").value("cafe.a"));
	}

	@Test
	void 인스타_계정_형식이_틀리면_400() throws Exception {
		for (String bad : new String[] {"cafe a", "카페", "a".repeat(31), "@@x"}) {
			createStore(storeJson(",\"instagramHandle\":\"" + bad + "\"")).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
	}

	@Test
	void 인스타_계정은_빈_문자열로_지운다() throws Exception {
		String id = createStoreOk(storeJson(",\"instagramHandle\":\"cafe\""));
		patchStore(id, "{\"instagramHandle\":\"\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.instagramHandle").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void 이름_좌표_검증() throws Exception {
		String[] bodies = {
				storeJson("").replace("\"가게\"", "\"   \""),
				storeJson("").replace("\"가게\"", "\"" + "가".repeat(81) + "\""),
				storeJson("").replace("37.52", "91"),
				storeJson("").replace("37.52", "-91"),
				storeJson("").replace("126.84", "181"),
				"{\"name\":\"가\",\"lat\":37,\"lng\":126}"
		};
		for (String body : bodies) {
			createStore(body).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		createStore(storeJson("").replace("\"가게\"", "\" 가게 \"")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("가게"));
	}

	@Test
	void 유형과_공개_여부를_바꾼다() throws Exception {
		String id = createStoreOk(storeJson(""));
		patchStore(id, "{\"storeType\":\"INDEPENDENT\",\"published\":true}").andExpect(status().isOk())
				.andExpect(jsonPath("$.storeType").value("INDEPENDENT"))
				.andExpect(jsonPath("$.published").value(true));
		assertThat(jdbc.queryForObject("select is_published from stores where id = ?::uuid", Boolean.class, id))
				.isTrue();
	}

	@Test
	void 공개한_적이_있는지_알려주고_첫_공개_시각은_바뀌지_않는다() throws Exception {
		String id = createStoreOk(storeJson(""));
		patchStore(id, "{\"storeType\":\"INDEPENDENT\"}").andExpect(jsonPath("$.everPublished").value(false));
		Instant first = Instant.parse("2026-03-01T00:00:00Z");
		clock.set(first);
		patchStore(id, "{\"published\":true}").andExpect(jsonPath("$.everPublished").value(true));
		Instant stored = jdbc.queryForObject("select first_published_at from stores where id = ?::uuid",
				java.sql.Timestamp.class, id).toInstant();
		assertThat(stored).isEqualTo(first);
		patchStore(id, "{\"published\":false}").andExpect(jsonPath("$.everPublished").value(true));
		clock.advance(Duration.ofDays(2));
		patchStore(id, "{\"published\":true}").andExpect(jsonPath("$.everPublished").value(true));
		assertThat(jdbc.queryForObject("select first_published_at from stores where id = ?::uuid",
				java.sql.Timestamp.class, id).toInstant()).isEqualTo(stored);
	}

	@Test
	void 보내지_않은_필드는_그대로다() throws Exception {
		int a = createArea("sinjung");
		String id = createStoreOk(storeJson(",\"instagramHandle\":\"cafe\",\"areaIds\":[" + a + "]"));
		patchStore(id, "{\"checkTier\":\"FREQUENT\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.checkTier").value("FREQUENT"))
				.andExpect(jsonPath("$.name").value("가게"))
				.andExpect(jsonPath("$.address").value("서울 양천구"))
				.andExpect(jsonPath("$.instagramHandle").value("cafe"))
				.andExpect(jsonPath("$.areaIds[0]").value(a));
		patchStore(id, "{\"name\":null,\"areaIds\":null,\"status\":\"CLOSED\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("가게"))
				.andExpect(jsonPath("$.status").value("CLOSED"))
				.andExpect(jsonPath("$.areaIds[0]").value(a));
	}

	@Test
	void 상권을_바꾼다() throws Exception {
		int a = createArea("sinjung");
		int b = createArea("mokdong");
		String id = createStoreOk(storeJson(",\"areaIds\":[" + a + "]"));
		patchStore(id, "{\"areaIds\":[" + b + "]}").andExpect(jsonPath("$.areaIds.length()").value(1))
				.andExpect(jsonPath("$.areaIds[0]").value(b));
		patchStore(id, "{\"areaIds\":[]}").andExpect(jsonPath("$.areaIds.length()").value(0));
	}

	@Test
	void 잘못된_값은_400() throws Exception {
		String id = createStoreOk(storeJson(""));
		patchStore(id, "{\"storeType\":\"HOT\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		patchStore(id, "{\"lat\":100}").andExpect(status().isBadRequest());
		patchStore(id, "{\"name\":\" \"}").andExpect(status().isBadRequest());
		patchStore(id, "{\"instagramHandle\":\"a b\"}").andExpect(status().isBadRequest());
	}

	@Test
	void 상권_목록에_null이_있으면_400() throws Exception {
		int a = createArea("sinjung");
		for (String list : new String[] {"[null]", "[" + a + ",null]", "[null," + a + "]"}) {
			createStore(storeJson(",\"areaIds\":" + list)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		String id = createStoreOk(storeJson(""));
		patchStore(id, "{\"areaIds\":[" + a + ",null]}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 없는_매장은_404_STORE_NOT_FOUND() throws Exception {
		patchStore(UUID.randomUUID().toString(), "{\"published\":true}").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
	}

	@Test
	void 잘못된_id_형식은_400() throws Exception {
		patchStore("abc", "{}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 수정하면_updated_at이_바뀐다() throws Exception {
		clock.set(Instant.parse("2026-12-21T01:00:00Z"));
		String id = createStoreOk(storeJson(""));
		clock.advance(Duration.ofMinutes(5));
		patchStore(id, "{\"name\":\"새 이름\"}").andExpect(status().isOk());
		Instant created = jdbc.queryForObject("select created_at from stores where id = ?::uuid", Instant.class, id);
		Instant updated = jdbc.queryForObject("select updated_at from stores where id = ?::uuid", Instant.class, id);
		assertThat(updated).isAfter(created);
	}

	@Test
	void 응답에_no_store_헤더가_있다() throws Exception {
		String id = createStoreOk(storeJson(""));
		createStore(storeJson("")).andExpect(header().string("Cache-Control", "private, no-store"));
		patchStore(id, "{}").andExpect(header().string("Cache-Control", "private, no-store"));
		mvc.perform(admin.auth(get("/api/admin/stores")))
				.andExpect(header().string("Cache-Control", "private, no-store"));
	}

	@Test
	void 로그인_없이는_401() throws Exception {
		mvc.perform(get("/api/admin/stores")).andExpect(status().isUnauthorized());
	}

	static String orderUrlJson(String url) {
		return ",\"orderUrl\":\"" + url + "\"";
	}

	static String orderUrlPatch(String url) {
		return "{\"orderUrl\":\"" + url + "\"}";
	}

	@Test
	void 예약_주문_링크를_저장하고_앞뒤_공백을_뗀다() throws Exception {
		createStore(storeJson(orderUrlJson("  https://booking.naver.com/x  "))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.orderUrl").value("https://booking.naver.com/x"));
		mvc.perform(admin.auth(get("/api/admin/stores")))
				.andExpect(jsonPath("$[0].orderUrl").value("https://booking.naver.com/x"));
	}

	@Test
	void 예약_주문_링크가_http가_아니면_400() throws Exception {
		String id = createStoreOk(storeJson(""));
		for (String url : new String[] { "javascript:alert(1)", "ftp://x", "booking.naver.com/x" }) {
			createStore(storeJson(orderUrlJson(url))).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
			patchStore(id, orderUrlPatch(url)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		assertThat(jdbc.queryForObject("select count(*) from stores", Integer.class)).isEqualTo(1);
	}

	@Test
	void 예약_주문_링크가_2000자를_넘으면_400() throws Exception {
		createStore(storeJson(orderUrlJson("https://" + "a".repeat(1993)))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		createStore(storeJson(orderUrlJson("https://" + "a".repeat(1992)))).andExpect(status().isCreated());
	}

	@Test
	void 빈_문자열로_수정하면_예약_주문_링크를_지운다() throws Exception {
		String id = createStoreOk(storeJson(orderUrlJson("https://a.example/1")));
		patchStore(id, "{\"name\":\"새 이름\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.orderUrl").value("https://a.example/1"));
		patchStore(id, orderUrlPatch("")).andExpect(status().isOk())
				.andExpect(jsonPath("$.orderUrl").value(org.hamcrest.Matchers.nullValue()));
		assertThat(jdbc.queryForObject("select order_url from stores", String.class)).isNull();
	}

	@Test
	void 등록에서_빈_예약_주문_링크는_없는_것으로_본다() throws Exception {
		createStore(storeJson(orderUrlJson("   "))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.orderUrl").value(org.hamcrest.Matchers.nullValue()));
		assertThat(jdbc.queryForObject("select order_url from stores", String.class)).isNull();
	}
}
