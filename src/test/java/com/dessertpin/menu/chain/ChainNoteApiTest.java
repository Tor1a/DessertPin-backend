package com.dessertpin.menu.chain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.RecordingPageRevalidator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class ChainNoteApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	MutableClock clock;

	AdminLogin admin;
	int menuId;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		clock.set(Instant.parse("2026-12-20T16:00:00Z")); // 서울 12-21 01:00
		admin = AdminLogin.login(mvc);
		menuId = PublicFixtures.menu(jdbc, "dujjonku", "두쫀쿠", "TRENDING");
		revalidator.reset();
	}

	@AfterEach
	void 정리() {
		clock.reset();
	}

	static String body(String brand, String product, String matchType, String checkedOn, String url) {
		return "{\"brandName\":\"" + brand + "\",\"productName\":\"" + product + "\",\"matchType\":\"" + matchType
				+ "\",\"checkedOn\":\"" + checkedOn + "\",\"sourceUrl\":\"" + url + "\"}";
	}

	static String valid(String brand) {
		return body(brand, "두쫀 모찌", "SIMILAR", "2026-12-20", "https://chain/a");
	}

	String base(int menu) {
		return "/api/admin/menus/" + menu + "/chain-notes";
	}

	ResultActions add(int menu, String json) throws Exception {
		return mvc.perform(admin.auth(post(base(menu))).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	long addOk(int menu, String json) throws Exception {
		String response = add(menu, json).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return ((Number) com.jayway.jsonpath.JsonPath.read(response, "$.id")).longValue();
	}

	ResultActions edit(int menu, long id, String json) throws Exception {
		return mvc.perform(admin.auth(put(base(menu) + "/" + id)).contentType(MediaType.APPLICATION_JSON)
				.content(json));
	}

	ResultActions remove(int menu, long id) throws Exception {
		return mvc.perform(admin.auth(delete(base(menu) + "/" + id)));
	}

	ResultActions detail() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + menuId))).andExpect(status().isOk());
	}

	int count() {
		return jdbc.queryForObject("select count(*) from menu_chain_notes", Integer.class);
	}

	@Test
	void 추가하면_201이고_상세에_실린다() throws Exception {
		detail().andExpect(jsonPath("$.chainNotes", empty()));
		add(menuId, body("  CU ", " 두바이 모찌 ", "SAME", "2026-12-21", "https://chain/a"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.brandName").value("CU"))
				.andExpect(jsonPath("$.productName").value("두바이 모찌"))
				.andExpect(jsonPath("$.matchType").value("SAME"))
				.andExpect(jsonPath("$.checkedOn").value("2026-12-21"))
				.andExpect(jsonPath("$.sourceUrl").value("https://chain/a"));
		detail()
				.andExpect(jsonPath("$.chainNotes.length()").value(1))
				.andExpect(jsonPath("$.chainNotes[0].id").isNumber())
				.andExpect(jsonPath("$.chainNotes[0].brandName").value("CU"))
				.andExpect(jsonPath("$.chainNotes[0].productName").value("두바이 모찌"))
				.andExpect(jsonPath("$.chainNotes[0].matchType").value("SAME"))
				.andExpect(jsonPath("$.chainNotes[0].checkedOn").value("2026-12-21"))
				.andExpect(jsonPath("$.chainNotes[0].sourceUrl").value("https://chain/a"));
	}

	@Test
	void 상품명_없는_예전_기록은_null로_보인다() throws Exception {
		PublicFixtures.chainNote(jdbc, menuId, "GS25", "https://chain/old", LocalDate.of(2026, 12, 1));
		detail()
				.andExpect(jsonPath("$.chainNotes[0].productName").value(nullValue()))
				.andExpect(jsonPath("$.chainNotes[0].matchType").value("SIMILAR"));
	}

	@Test
	void 수정한다() throws Exception {
		long id = addOk(menuId, valid("CU"));
		edit(menuId, id, body("GS25", "새 상품", "SAME", "2026-12-19", "http://chain/b"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.brandName").value("GS25"));
		detail()
				.andExpect(jsonPath("$.chainNotes.length()").value(1))
				.andExpect(jsonPath("$.chainNotes[0].productName").value("새 상품"))
				.andExpect(jsonPath("$.chainNotes[0].matchType").value("SAME"))
				.andExpect(jsonPath("$.chainNotes[0].checkedOn").value("2026-12-19"))
				.andExpect(jsonPath("$.chainNotes[0].sourceUrl").value("http://chain/b"));
		// 브랜드를 그대로 둔 수정은 자기 자신과 중복이 아니다
		edit(menuId, id, valid("GS25")).andExpect(status().isOk());
	}

	@Test
	void 삭제한다() throws Exception {
		long id = addOk(menuId, valid("CU"));
		remove(menuId, id).andExpect(status().isNoContent());
		detail().andExpect(jsonPath("$.chainNotes", empty()));
		remove(menuId, id)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAIN_NOTE_NOT_FOUND"));
	}

	@Test
	void 같은_메뉴의_같은_브랜드는_409() throws Exception {
		addOk(menuId, valid("CU"));
		add(menuId, valid(" CU "))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_CHAIN_BRAND"));
		long other = addOk(menuId, valid("GS25"));
		edit(menuId, other, valid("CU"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_CHAIN_BRAND"));
		// 다른 메뉴에는 같은 브랜드를 둘 수 있다
		addOk(PublicFixtures.menu(jdbc, "butter-tteok", "버터떡", "TRENDING"), valid("CU"));
	}

	@Test
	void 출처는_http_주소만_받는다() throws Exception {
		for (String url : List.of("javascript:alert(1)", "ftp://chain/a", "", "chain/a", "https://")) {
			add(menuId, body("CU", "상품", "SAME", "2026-12-20", url))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		long id = addOk(menuId, valid("CU"));
		edit(menuId, id, body("CU", "상품", "SAME", "2026-12-20", "javascript:alert(1)"))
				.andExpect(status().isBadRequest());
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void 확인일이_서울_기준_오늘_이후면_400() throws Exception {
		add(menuId, body("CU", "상품", "SAME", "2026-12-22", "https://chain/a"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		// UTC로는 아직 12-20이지만 서울은 12-21이다
		long id = addOk(menuId, body("CU", "상품", "SAME", "2026-12-21", "https://chain/a"));
		edit(menuId, id, body("CU", "상품", "SAME", "2026-12-22", "https://chain/a"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 필수_값과_길이_제한() throws Exception {
		add(menuId, valid("가".repeat(41))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		add(menuId, valid("   ")).andExpect(status().isBadRequest());
		add(menuId, body("CU", "가".repeat(61), "SAME", "2026-12-20", "https://chain/a"))
				.andExpect(status().isBadRequest());
		add(menuId, body("CU", "  ", "SAME", "2026-12-20", "https://chain/a")).andExpect(status().isBadRequest());
		add(menuId, body("CU", "상품", "NOPE", "2026-12-20", "https://chain/a")).andExpect(status().isBadRequest());
		add(menuId, "{\"brandName\":\"CU\",\"sourceUrl\":\"https://chain/a\"}").andExpect(status().isBadRequest());
		assertThat(count()).isZero();
		addOk(menuId, body("가".repeat(40), "가".repeat(60), "SAME", "2026-12-20", "https://chain/a"));
	}

	@Test
	void 다른_메뉴의_id로는_수정_삭제할_수_없다() throws Exception {
		int other = PublicFixtures.menu(jdbc, "butter-tteok", "버터떡", "TRENDING");
		long id = addOk(menuId, valid("CU"));
		edit(other, id, valid("GS25"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAIN_NOTE_NOT_FOUND"));
		remove(other, id)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAIN_NOTE_NOT_FOUND"));
		assertThat(jdbc.queryForObject("select brand_name from menu_chain_notes where id = ?", String.class, id))
				.isEqualTo("CU");
	}

	@Test
	void 없는_메뉴는_404() throws Exception {
		add(999, valid("CU")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
		edit(999, 1, valid("CU")).andExpect(status().isNotFound());
		remove(999, 1).andExpect(status().isNotFound());
	}

	@Test
	void 로그인_없이는_401() throws Exception {
		var csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		for (var request : List.of(post(base(menuId)), put(base(menuId) + "/1"), delete(base(menuId) + "/1"))) {
			mvc.perform(request.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
					.contentType(MediaType.APPLICATION_JSON).content(valid("CU")))
					.andExpect(status().isUnauthorized());
		}
		assertThat(count()).isZero();
	}

	@Test
	void 공개_응답에_상품명과_동일_여부가_실린다() throws Exception {
		addOk(menuId, body("CU", "두바이 모찌", "SAME", "2026-12-20", "https://chain/a"));
		PublicFixtures.chainNote(jdbc, menuId, "GS25", "https://chain/old", LocalDate.of(2026, 12, 1));
		mvc.perform(get("/api/public/menus/dujjonku/places"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.chainNotes[0].brandName").value("CU"))
				.andExpect(jsonPath("$.chainNotes[0].sourceUrl").value("https://chain/a"))
				.andExpect(jsonPath("$.chainNotes[0].checkedOn").value("2026-12-20"))
				.andExpect(jsonPath("$.chainNotes[0].productName").value("두바이 모찌"))
				.andExpect(jsonPath("$.chainNotes[0].matchType").value("SAME"))
				.andExpect(jsonPath("$.chainNotes[1].productName").value(nullValue()))
				.andExpect(jsonPath("$.chainNotes[1].matchType").value("SIMILAR"));
	}

	@Test
	void 추가_수정_삭제는_공개_경로를_재생성한다() throws Exception {
		int area = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.50, 126.76);
		PublicFixtures.sell(jdbc, PublicFixtures.publicStore(jdbc, "가게", 37.50, 126.76, area), menuId, null,
				"2 days");
		List<String> paths = List.of("/", "/menus/dujjonku", "/sinjung/dujjonku");

		long id = addOk(menuId, valid("CU"));
		assertThat(revalidator.calls()).containsExactly(paths);

		revalidator.reset();
		edit(menuId, id, valid("GS25")).andExpect(status().isOk());
		assertThat(revalidator.calls()).containsExactly(paths);

		revalidator.reset();
		remove(menuId, id).andExpect(status().isNoContent());
		assertThat(revalidator.calls()).containsExactly(paths);
	}

	@Test
	void 후보_메뉴와_실패한_요청은_재생성하지_않는다() throws Exception {
		int candidate = PublicFixtures.menu(jdbc, "butter-tteok", "버터떡", "CANDIDATE");
		addOk(candidate, valid("CU"));
		add(candidate, valid("CU")).andExpect(status().isConflict());
		remove(menuId, 999).andExpect(status().isNotFound());
		assertThat(revalidator.calls()).isEmpty();
	}
}
