package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuTermApiTest extends IntegrationTest {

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

	ResultActions createMenu(String name, String slug) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}"));
	}

	int menu(String name, String slug) throws Exception {
		String json = createMenu(name, slug).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	ResultActions addTerm(int menuId, String term, String relation) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/menus/" + menuId + "/terms"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"term\":\"" + term + "\",\"relation\":\"" + relation + "\"}"));
	}

	int addOk(int menuId, String term, String relation) throws Exception {
		String json = addTerm(menuId, term, relation).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.id")).intValue();
	}

	ResultActions deleteTerm(int menuId, long termId) throws Exception {
		return mvc.perform(admin.auth(delete("/api/admin/menus/" + menuId + "/terms/" + termId)));
	}

	@Test
	void 메뉴를_등록하면_대표명이_표기로_들어간다() throws Exception {
		int id = menu("Dubai Cookie", "dubai-cookie");
		mvc.perform(admin.auth(get("/api/admin/menus/" + id + "/terms")))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].term").value("dubaicookie"))
				.andExpect(jsonPath("$[0].relation").value("ALIAS"));
	}

	@Test
	void 없는_메뉴의_표기_목록은_404() throws Exception {
		mvc.perform(admin.auth(get("/api/admin/menus/999/terms")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void 표기를_추가하면_정규화해서_저장한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addTerm(id, " Dubai  Cookie ", "ALIAS")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.term").value("dubaicookie"))
				.andExpect(jsonPath("$.relation").value("ALIAS"));
		mvc.perform(admin.auth(get("/api/admin/menus/" + id + "/terms")))
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].term").value("두쫀쿠"))
				.andExpect(jsonPath("$[1].term").value("dubaicookie"));
	}

	@Test
	void 띄어쓰기와_대소문자만_다른_표기는_중복이다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, "Dubai Cookie", "ALIAS");
		addTerm(id, "dubaicookie", "ALIAS")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TERM"));
		addTerm(id, "DUBAI  COOKIE ", "ALIAS").andExpect(status().isConflict());
		// 같은 메뉴에 같은 관계로 이미 있는 관련 브랜드도 409
		addOk(id, "Brand A", "RELATED_BRAND");
		addTerm(id, "branda", "RELATED_BRAND")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TERM"));
	}

	@Test
	void 다른_메뉴의_표기는_등록할_수_없고_어느_메뉴인지_알려준다() throws Exception {
		int a = menu("두쫀쿠", "dujjonku");
		int b = menu("버터떡", "butter-tteok");
		addOk(a, "dubai cookie", "ALIAS");
		addTerm(b, "Dubai Cookie", "ALIAS")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TERM"))
				.andExpect(jsonPath("$.message").value("이미 '두쫀쿠'의 표기입니다: dubaicookie"));
	}

	@Test
	void 관련_브랜드는_여러_메뉴에_등록된다() throws Exception {
		int a = menu("두쫀쿠", "dujjonku");
		int b = menu("버터떡", "butter-tteok");
		addOk(a, "노티드", "RELATED_BRAND");
		addOk(b, "노티드", "RELATED_BRAND");
		assertThat(jdbc.queryForObject("select count(*) from menu_terms where relation = 'RELATED_BRAND'",
				Integer.class)).isEqualTo(2);
	}

	@Test
	void 같은_단어를_표기와_관련_브랜드로_함께_둘_수_있다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addOk(id, "노티드", "ALIAS");
		addOk(id, "노티드", "RELATED_BRAND");
		mvc.perform(admin.auth(get("/api/admin/menus/" + id + "/terms")))
				.andExpect(jsonPath("$.length()").value(3));
	}

	@Test
	void 표기를_지운다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		int termId = addOk(id, "dubai", "ALIAS");
		deleteTerm(id, termId).andExpect(status().isNoContent());
		mvc.perform(admin.auth(get("/api/admin/menus/" + id + "/terms")))
				.andExpect(jsonPath("$.length()").value(1));
		// 지운 뒤에는 다시 등록할 수 있다
		addOk(id, "dubai", "ALIAS");
	}

	@Test
	void 대표명_표기는_지울_수_없다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		long nameTerm = jdbc.queryForObject("select id from menu_terms where menu_id = ?", Long.class, id);
		deleteTerm(id, nameTerm)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TERM_IS_MENU_NAME"));
		assertThat(jdbc.queryForObject("select count(*) from menu_terms", Integer.class)).isEqualTo(1);
	}

	@Test
	void 다른_메뉴의_표기_id로는_지울_수_없다() throws Exception {
		int a = menu("두쫀쿠", "dujjonku");
		int b = menu("버터떡", "butter-tteok");
		int termId = addOk(a, "dubai", "ALIAS");
		deleteTerm(b, termId)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TERM_NOT_FOUND"));
		assertThat(jdbc.queryForObject("select count(*) from menu_terms where id = ?", Integer.class, termId))
				.isEqualTo(1);
	}

	@Test
	void 대표명이_다른_메뉴의_표기면_메뉴_등록이_거부된다() throws Exception {
		int a = menu("두쫀쿠", "dujjonku");
		addOk(a, "Butter Tteok", "ALIAS");
		createMenu("butter tteok", "butter-tteok")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TERM"));
		assertThat(jdbc.queryForObject("select count(*) from menus", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from menu_terms", Integer.class)).isEqualTo(2);
	}

	@Test
	void 빈_표기는_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		addTerm(id, "", "ALIAS").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		addTerm(id, "   ", "ALIAS").andExpect(status().isBadRequest());
		addTerm(id, "a".repeat(51), "ALIAS").andExpect(status().isBadRequest());
		addTerm(id, "가", "NOPE").andExpect(status().isBadRequest());
		mvc.perform(admin.auth(post("/api/admin/menus/" + id + "/terms")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"term\":\"가\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void 없는_메뉴에_표기를_추가하면_404() throws Exception {
		addTerm(999, "가", "ALIAS").andExpect(status().isNotFound());
	}
}
