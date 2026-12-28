package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuIntroApiTest extends IntegrationTest {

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

	ResultActions detail(int id) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + id))).andExpect(status().isOk());
	}

	@Test
	void 소개_재료_식감을_저장하고_상세에_싣는다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, """
				{"description":"  피스타치오 크림 쿠키 ","ingredients":[" 피스타치오","카다이프","피스타치오"],"textures":["쫀득"]}""")
				.andExpect(status().isOk());
		detail(id)
				.andExpect(jsonPath("$.description").value("피스타치오 크림 쿠키"))
				.andExpect(jsonPath("$.ingredients", contains("피스타치오", "카다이프")))
				.andExpect(jsonPath("$.textures", contains("쫀득")));
	}

	@Test
	void 새_메뉴는_소개가_없고_재료_식감은_빈_목록이다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		detail(id)
				.andExpect(jsonPath("$.description").value(nullValue()))
				.andExpect(jsonPath("$.ingredients", empty()))
				.andExpect(jsonPath("$.textures", empty()));
	}

	@Test
	void 빈_소개는_지운다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"description\":\"소개\"}").andExpect(status().isOk());
		update(id, "{\"description\":\"\"}").andExpect(status().isOk());
		detail(id).andExpect(jsonPath("$.description").value(nullValue()));
	}

	@Test
	void 재료_식감_배열은_통째로_바꾸고_빈_배열은_비운다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"ingredients\":[\"a\",\"b\"],\"textures\":[\"c\"]}").andExpect(status().isOk());
		update(id, "{\"ingredients\":[\"d\"],\"textures\":[]}").andExpect(status().isOk());
		detail(id)
				.andExpect(jsonPath("$.ingredients", contains("d")))
				.andExpect(jsonPath("$.textures", empty()));
	}

	@Test
	void 보내지_않은_칸은_그대로() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"description\":\"소개\",\"ingredients\":[\"피스타치오\"],\"textures\":[\"쫀득\"]}")
				.andExpect(status().isOk());
		update(id, "{\"name\":\"새이름\"}").andExpect(status().isOk());
		detail(id)
				.andExpect(jsonPath("$.name").value("새이름"))
				.andExpect(jsonPath("$.description").value("소개"))
				.andExpect(jsonPath("$.ingredients", contains("피스타치오")))
				.andExpect(jsonPath("$.textures", contains("쫀득")));
	}

	@Test
	void 소개_81자는_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"description\":\"" + "가".repeat(80) + "\"}").andExpect(status().isOk());
		update(id, "{\"description\":\"" + "가".repeat(81) + "\"}").andExpect(status().isBadRequest());
	}

	@Test
	void 재료_6개는_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"ingredients\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\"]}").andExpect(status().isBadRequest());
		update(id, "{\"textures\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\"]}").andExpect(status().isBadRequest());
	}

	@Test
	void 재료_항목_21자는_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"ingredients\":[\"" + "가".repeat(20) + "\"]}").andExpect(status().isOk());
		update(id, "{\"ingredients\":[\"" + "가".repeat(21) + "\"]}").andExpect(status().isBadRequest());
		update(id, "{\"textures\":[\"" + "가".repeat(21) + "\"]}").andExpect(status().isBadRequest());
	}

	@Test
	void 공백뿐인_재료_항목은_400() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "CANDIDATE");
		update(id, "{\"ingredients\":[\"   \"]}").andExpect(status().isBadRequest());
		update(id, "{\"textures\":[null]}").andExpect(status().isBadRequest());
	}

	@Test
	void 소개를_바꾸면_공개_메뉴는_재검증한다() throws Exception {
		int trending = menu("두쫀쿠", "dujjonku", "TRENDING");
		update(trending, "{\"description\":\"소개\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/menus/dujjonku");

		int candidate = menu("버터떡", "butter-tteok", "CANDIDATE");
		update(candidate, "{\"description\":\"소개\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 같은_소개를_다시_보내면_재검증하지_않는다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "TRENDING");
		String body = "{\"description\":\"소개\",\"ingredients\":[\"a\"],\"textures\":[\"b\"]}";
		update(id, body).andExpect(status().isOk());
		revalidator.reset();
		update(id, body).andExpect(status().isOk());
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 이름과_소개를_함께_바꾸면_한_번만_재검증한다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku", "TRENDING");
		update(id, "{\"name\":\"새이름\",\"description\":\"소개\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).hasSize(1);
	}
}
