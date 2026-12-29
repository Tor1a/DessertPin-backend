package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuDeleteApiTest extends IntegrationTest {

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

	int menu(String name, String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.id");
	}

	ResultActions remove(int id) throws Exception {
		return mvc.perform(admin.auth(delete("/api/admin/menus/" + id)));
	}

	int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	@Test
	void 후보_메뉴를_지우면_표기와_신호도_함께_지워진다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) values ('두쫀쿠쿠', ?, 'ALIAS')", id);
		jdbc.update("insert into menu_signals(menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())", id);
		assertThat(count("menu_terms")).isEqualTo(2);

		remove(id).andExpect(status().isNoContent());

		assertThat(count("menus")).isZero();
		assertThat(count("menu_terms")).isZero();
		assertThat(count("menu_signals")).isZero();
	}

	@Test
	void 조사_기록과_판매_관계가_있는_후보_메뉴도_지워진다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		int other = menu("다른 메뉴", "other");
		UUID store = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', '서울', 37.5, 126.8, 'INDEPENDENT', 'ACTIVE', true) returning id
			""", UUID.class);
		int area = jdbc.queryForObject(
				"insert into areas(slug, name, center_lat, center_lng) values ('a', '상권', 37.5, 126.8) returning id",
				Integer.class);
		// 후보 메뉴도 조사한다: 실제 조사 API로 조사 기록과 판매 관계를 만든다.
		mvc.perform(admin.auth(post("/api/admin/stores/" + store + "/checks")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"entries\":[{\"menuId\":" + id
						+ ",\"result\":\"FOUND\",\"sourceType\":\"VISIT\"},{\"menuId\":" + other
						+ ",\"result\":\"FOUND\",\"sourceType\":\"VISIT\"}]}"))
				.andExpect(status().isOk());
		assertThat(count("menu_checks")).isEqualTo(2);
		assertThat(count("store_menus")).isEqualTo(2);
		// 아직 아무 기능도 쓰지 않는 표들에 행이 있어도 지워져야 한다.
		jdbc.update("insert into menu_chain_notes values (?, '브랜드', 'https://x', current_date)", id);
		jdbc.update("insert into search_events(query_normalized, menu_id, area_id, result_count) values ('q', ?, ?, 1)",
				id, area);
		jdbc.update("insert into arrival_alerts(menu_id, area_id, contact) values (?, ?, 'a@b.c')", id, area);
		jdbc.update("insert into reports(kind, menu_id, store_id, visitor_id) values ('ENDED', ?, ?, gen_random_uuid())",
				id, store);
		jdbc.update("insert into store_rechecks values (?, ?, now(), 'ENDED')", store, id);
		jdbc.update("insert into menu_signals(menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())", id);

		remove(id).andExpect(status().isNoContent());

		assertThat(count("menus")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from menu_checks where menu_id = ?", Integer.class, id)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from store_menus where menu_id = ?", Integer.class, id)).isZero();
		assertThat(count("menu_checks")).isEqualTo(1);
		assertThat(count("store_menus")).isEqualTo(1);
		assertThat(count("menu_signals")).isZero();
		assertThat(count("menu_chain_notes")).isZero();
		assertThat(count("search_events")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select menu_id from search_events", Integer.class)).isNull();
		assertThat(count("arrival_alerts")).isZero();
		assertThat(count("reports")).isZero();
		assertThat(count("store_rechecks")).isZero();
		assertThat(count("stores")).isEqualTo(1);
	}

	@Test
	void 유행_중인_메뉴는_지울_수_없다() throws Exception {
		notDeletable("TRENDING");
	}

	@Test
	void 보관된_메뉴도_지울_수_없다() throws Exception {
		notDeletable("ARCHIVED");
	}

	void notDeletable(String status) throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		jdbc.update("update menus set status = ? where id = ?", status, id);
		jdbc.update("insert into menu_signals(menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())", id);
		int menus = count("menus");
		int terms = count("menu_terms");
		int signals = count("menu_signals");

		remove(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MENU_NOT_DELETABLE"))
				.andExpect(jsonPath("$.message").value("공개된 적이 있는 메뉴는 지울 수 없습니다. 보관 상태로 바꾸세요."));

		assertThat(count("menus")).isEqualTo(menus);
		assertThat(count("menu_terms")).isEqualTo(terms);
		assertThat(count("menu_signals")).isEqualTo(signals);
	}

	@Test
	void 없는_메뉴는_404() throws Exception {
		remove(9999).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}
}
