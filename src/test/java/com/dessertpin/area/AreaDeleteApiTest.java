package com.dessertpin.area;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class AreaDeleteApiTest extends IntegrationTest {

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

	int area(String slug) {
		return jdbc.queryForObject(
				"insert into areas(slug, name, center_lat, center_lng) values (?, '상권', 37.5, 126.8) returning id",
				Integer.class, slug);
	}

	int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	@Test
	void 매장이_없는_상권을_지운다() throws Exception {
		int id = area("a");
		int menu = jdbc.queryForObject("insert into menus(slug, name) values ('m', 'm') returning id", Integer.class);
		jdbc.update("insert into search_events(query_normalized, menu_id, area_id, result_count) values ('q', ?, ?, 1)",
				menu, id);
		int other = area("b");

		mvc.perform(admin.auth(delete("/api/admin/areas/" + id))).andExpect(status().isNoContent());

		assertThat(count("areas")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select id from areas", Integer.class)).isEqualTo(other);
		assertThat(count("search_events")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select area_id from search_events", Integer.class)).isNull();
		assertThat(count("menus")).isEqualTo(1);
	}

	@Test
	void 도착_알림_신청이_있는_상권은_지울_수_없다() throws Exception {
		int id = area("a");
		int menu = jdbc.queryForObject("insert into menus(slug, name) values ('m', 'm') returning id", Integer.class);
		jdbc.update("insert into arrival_alerts(menu_id, area_id, contact) values (?, ?, 'a@b.c')", menu, id);
		jdbc.update("insert into search_events(query_normalized, menu_id, area_id, result_count) values ('q', ?, ?, 1)",
				menu, id);

		mvc.perform(admin.auth(delete("/api/admin/areas/" + id))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("AREA_IN_USE"));

		assertThat(count("areas")).isEqualTo(1);
		assertThat(count("arrival_alerts")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select area_id from search_events", Integer.class)).isEqualTo(id);
	}

	@Test
	void 매장이_속한_상권은_지울_수_없고_매장_수를_알려준다() throws Exception {
		int id = area("a");
		UUID store = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng) values ('가게', '서울', 37.5, 126.8) returning id
			""", UUID.class);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", store, id);

		mvc.perform(admin.auth(delete("/api/admin/areas/" + id))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("AREA_IN_USE"))
				.andExpect(jsonPath("$.message").value("이 상권에 속한 매장이 1곳 있습니다."));

		assertThat(count("areas")).isEqualTo(1);
		assertThat(count("store_areas")).isEqualTo(1);
	}

	@Test
	void 없는_상권은_404() throws Exception {
		mvc.perform(admin.auth(delete("/api/admin/areas/9999"))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("AREA_NOT_FOUND"));
	}
}
