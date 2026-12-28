package com.dessertpin.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class StoreDeleteApiTest extends IntegrationTest {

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

	UUID store(boolean published) {
		return jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', '서울', 37.5, 126.8, 'INDEPENDENT', 'ACTIVE', ?) returning id
			""", UUID.class, published);
	}

	int menu(String slug, String status) {
		return jdbc.queryForObject("insert into menus(slug, name, status) values (?, ?, ?) returning id",
				Integer.class, slug, slug + "-이름", status);
	}

	void check(UUID store, int menuId) throws Exception {
		mvc.perform(admin.auth(post("/api/admin/stores/" + store + "/checks")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + UUID.randomUUID() + "\",\"entries\":[{\"menuId\":" + menuId
						+ ",\"result\":\"FOUND\",\"sourceType\":\"VISIT\"}]}"))
				.andExpect(status().isOk());
	}

	ResultActions remove(UUID id) throws Exception {
		return mvc.perform(admin.auth(delete("/api/admin/stores/" + id)));
	}

	int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	@Test
	void 비공개_매장을_지우면_조사_기록과_판매_관계도_지워진다() throws Exception {
		UUID target = store(true);
		UUID keep = store(true);
		int menu = menu("cand", "CANDIDATE");
		int area = jdbc.queryForObject(
				"insert into areas(slug, name, center_lat, center_lng) values ('a', '상권', 37.5, 126.8) returning id",
				Integer.class);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", target, area);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", keep, area);
		check(target, menu);
		check(keep, menu);
		jdbc.update("insert into reports(kind, menu_id, store_id, visitor_id) values ('ENDED', ?, ?, gen_random_uuid())",
				menu, target);
		// 승인 때 연결한 매장을 지우면 제보 이력은 남고 연결만 끊긴다.
		jdbc.update("""
				insert into reports(kind, menu_id, store_name, area_id, visitor_id, status, linked_store_id)
				values ('NEW_STORE', ?, '새 가게', ?, gen_random_uuid(), 'ACCEPTED', ?)
				""", menu, area, target);
		jdbc.update("insert into store_rechecks values (?, ?, now(), 'NEW_STORE')", target, menu);
		jdbc.update("update stores set is_published = false where id = ?", target);

		remove(target).andExpect(status().isNoContent());

		assertThat(jdbc.queryForObject("select count(*) from stores where id = ?", Integer.class, target)).isZero();
		assertThat(count("stores")).isEqualTo(1);
		assertThat(count("menu_checks")).isEqualTo(1);
		assertThat(count("store_menus")).isEqualTo(1);
		assertThat(count("store_areas")).isEqualTo(1);
		assertThat(count("reports")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select linked_store_id from reports", UUID.class)).isNull();
		assertThat(count("store_rechecks")).isZero();
		assertThat(count("areas")).isEqualTo(1);
		assertThat(count("menus")).isEqualTo(1);
	}

	@Test
	void 공개_중인_매장은_지울_수_없다() throws Exception {
		UUID id = store(true);
		int menu = menu("cand", "CANDIDATE");
		check(id, menu);
		int stores = count("stores");
		int checks = count("menu_checks");
		int listings = count("store_menus");
		revalidator.reset();

		remove(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STORE_NOT_DELETABLE"))
				.andExpect(jsonPath("$.message").value("공개한 적이 있는 매장은 지울 수 없습니다."));

		assertThat(count("stores")).isEqualTo(stores);
		assertThat(count("menu_checks")).isEqualTo(checks);
		assertThat(count("store_menus")).isEqualTo(listings);
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 공개_메뉴를_팔던_매장을_지우면_재생성을_요청한다() throws Exception {
		UUID id = store(true);
		check(id, menu("dujjonku", "TRENDING"));
		check(id, menu("cand", "CANDIDATE"));
		jdbc.update("update stores set is_published = false where id = ?", id);
		revalidator.reset();

		remove(id).andExpect(status().isNoContent());

		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku");
	}

	@Test
	void 판매_관계가_없는_매장을_지우면_재생성을_요청하지_않는다() throws Exception {
		UUID id = store(false);

		remove(id).andExpect(status().isNoContent());

		assertThat(count("stores")).isZero();
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 후보_메뉴만_팔던_매장을_지워도_재생성을_요청하지_않는다() throws Exception {
		UUID id = store(true);
		check(id, menu("cand", "CANDIDATE"));
		jdbc.update("update stores set is_published = false where id = ?", id);
		revalidator.reset();

		remove(id).andExpect(status().isNoContent());

		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 한_번이라도_공개한_매장은_비공개로_돌려도_지울_수_없다() throws Exception {
		UUID id = store(false);
		int area = jdbc.queryForObject(
				"insert into areas(slug, name, center_lat, center_lng) values ('a', '상권', 37.5, 126.8) returning id",
				Integer.class);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", id, area);
		check(id, menu("cand", "CANDIDATE"));
		mvc.perform(admin.auth(patch("/api/admin/stores/" + id)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"published\":true}")).andExpect(status().isOk());
		mvc.perform(admin.auth(patch("/api/admin/stores/" + id)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"published\":false}")).andExpect(status().isOk());

		remove(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STORE_NOT_DELETABLE"))
				.andExpect(jsonPath("$.message").value("공개한 적이 있는 매장은 지울 수 없습니다."));

		assertThat(count("stores")).isEqualTo(1);
		assertThat(count("store_areas")).isEqualTo(1);
		assertThat(count("store_menus")).isEqualTo(1);
		assertThat(count("menu_checks")).isEqualTo(1);
	}

	@Test
	void 없는_매장은_404() throws Exception {
		remove(UUID.randomUUID()).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
	}
}
