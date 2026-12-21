package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuUpdateApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		admin = AdminLogin.login(mvc);
		revalidator.reset();
	}

	int menu(String name, String slug, String status) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		int id = com.jayway.jsonpath.JsonPath.read(json, "$.id");
		if (!"CANDIDATE".equals(status)) {
			jdbc.update("update menus set status = ? where id = ?", status, id);
		}
		revalidator.reset();
		return id;
	}

	ResultActions update(int id, String body) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + id)).contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	List<String> terms(int id) {
		return jdbc.queryForList("select term_normalized from menu_terms where menu_id = ? and relation = 'ALIAS' order by id",
				String.class, id);
	}

	@Test
	void 이름을_바꾸면_대표명_표기도_바뀐다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"name\":\" Dubai Cookie \"}")
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.name").value("Dubai Cookie"))
				.andExpect(jsonPath("$.slug").value("dujjonku"));
		assertThat(terms(id)).containsExactly("dubaicookie");
	}

	@Test
	void 새_이름의_표기가_이미_그_메뉴에_있으면_그대로_둔다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) values ('dubai', ?, 'ALIAS')", id);
		update(id, "{\"name\":\"Dubai\"}").andExpect(status().isOk());
		assertThat(terms(id)).containsExactly("dubai");
	}

	@Test
	void 새_이름의_표기가_다른_메뉴의_표기면_409이고_아무것도_바뀌지_않는다() throws Exception {
		int a = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		int b = menu("버터떡", "butter-tteok", "CANDIDATE");
		update(b, "{\"name\":\"두 쫀 쿠\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TERM"));
		assertThat(jdbc.queryForObject("select name from menus where id = ?", String.class, b)).isEqualTo("버터떡");
		assertThat(terms(b)).containsExactly("버터떡");
		assertThat(terms(a)).containsExactly("두쫀쿠");
	}

	@Test
	void 이미_있는_이름으로는_바꿀_수_없다() throws Exception {
		menu("두쫀쿠", "dujjonku", "CANDIDATE");
		int b = menu("버터떡", "butter-tteok", "CANDIDATE");
		update(b, "{\"name\":\"두쫀쿠\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));
		update(b, "{\"slug\":\"dujjonku\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));
	}

	@Test
	void 공개_메뉴의_slug를_바꾸면_이전_주소와_새_주소를_재생성한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "TRENDING");
		update(id, "{\"slug\":\"dujjonku-new\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.slug").value("dujjonku-new"));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku", "/menus/dujjonku-new");
	}

	@Test
	void 공개_메뉴의_이름만_바꾸면_홈과_메뉴_페이지를_한_번_재생성한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "STEADY");
		update(id, "{\"name\":\"두바이쫀득쿠키\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku");
	}

	@Test
	void 후보_메뉴는_바꿔도_재생성을_요청하지_않는다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"name\":\"다른\",\"slug\":\"other\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 같은_값으로_보내면_재생성을_요청하지_않는다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "TRENDING");
		update(id, "{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 보내지_않은_필드는_그대로다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"slug\":\"new-slug\"}")
				.andExpect(jsonPath("$.name").value("두쫀쿠"))
				.andExpect(jsonPath("$.slug").value("new-slug"));
		update(id, "{}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("두쫀쿠"))
				.andExpect(jsonPath("$.slug").value("new-slug"));
		assertThat(terms(id)).containsExactly("두쫀쿠");
	}

	@Test
	void 잘못된_값은_400이고_없는_메뉴는_404() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"name\":\"   \"}").andExpect(status().isBadRequest());
		update(id, "{\"slug\":\"Bad Slug\"}").andExpect(status().isBadRequest());
		update(999, "{\"name\":\"가\"}").andExpect(status().isNotFound());
	}
}
