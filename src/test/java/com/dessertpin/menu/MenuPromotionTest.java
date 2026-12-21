package com.dessertpin.menu;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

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

class MenuPromotionTest extends IntegrationTest {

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

	int menu() throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}")).andExpect(status().isCreated()).andReturn()
				.getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	void signal(int id, String type, String sourceKey) {
		jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, observed_at) values (?, ?, ?, now())",
				id, type, sourceKey);
	}

	ResultActions promote(int id) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + id + "/status"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"TRENDING\"}"));
	}

	String statusOf(int id) {
		return jdbc.queryForObject("select status from menus where id = ?", String.class, id);
	}

	@Test
	void 신호가_부족하면_승격이_거부된다() throws Exception {
		int id = menu();
		promote(id).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_SIGNALS"))
				.andExpect(jsonPath("$.message").value("서로 다른 종류의 신호가 2종 이상 필요합니다. 현재 인정된 신호: 없음"));
		signal(id, "EXTERNAL_DEMAND", null);
		promote(id).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message")
						.value("서로 다른 종류의 신호가 2종 이상 필요합니다. 현재 인정된 신호: 외부 수요"));
		assertThat(statusOf(id)).isEqualTo("CANDIDATE");
	}

	@Test
	void 같은_출처를_인용한_신호들로는_승격할_수_없다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "post-1");
		signal(id, "SUPPLY", "post-1");
		signal(id, "OBSERVATION", "post-1");
		promote(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_SIGNALS"));
		assertThat(statusOf(id)).isEqualTo("CANDIDATE");
	}

	@Test
	void 같은_두_게시물을_공급과_관측으로_나눠_넣어도_승격할_수_없다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "cafe.a");
		signal(id, "SUPPLY", "cafe.b");
		signal(id, "OBSERVATION", "cafe.a");
		signal(id, "OBSERVATION", "cafe.b");
		promote(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_SIGNALS"));
		assertThat(statusOf(id)).isEqualTo("CANDIDATE");
	}

	@Test
	void 신호가_두_종류면_승격된다() throws Exception {
		int id = menu();
		signal(id, "EXTERNAL_DEMAND", null);
		signal(id, "SUPPLY", "cafe.a");
		signal(id, "SUPPLY", "cafe.b");
		promote(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TRENDING"));
		assertThat(statusOf(id)).isEqualTo("TRENDING");
		assertThat(jdbc.queryForObject("select count(*) from menu_signals where menu_id = ?", Integer.class, id))
				.isEqualTo(3);
	}

	@Test
	void 식은_메뉴는_신호_없이도_다시_유행으로_올릴_수_있다() throws Exception {
		int id = menu();
		jdbc.update("update menus set status = 'FADING' where id = ?", id);
		promote(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TRENDING"));
	}
}
