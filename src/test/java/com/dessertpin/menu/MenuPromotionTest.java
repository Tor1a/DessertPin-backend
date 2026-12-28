package com.dessertpin.menu;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuPromotionTest extends IntegrationTest {

	static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");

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

	int menu() throws Exception {
		return menu("두쫀쿠", "dujjonku");
	}

	int menu(String name, String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}")).andExpect(status().isCreated()).andReturn()
				.getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	void signal(int id, String type, String sourceKey) {
		signal(id, type, sourceKey, Instant.now(clock));
	}

	void signal(int id, String type, String sourceKey, Instant observedAt) {
		signal(id, type, sourceKey, null, observedAt);
	}

	void signal(int id, String type, String sourceKey, String evidenceUrl, Instant observedAt) {
		jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, evidence_url, observed_at)"
				+ " values (?, ?, ?, ?, ?)", id, type, sourceKey, evidenceUrl, Timestamp.from(observedAt));
	}

	Instant daysAgo(int days) {
		return NOW.minus(Duration.ofDays(days));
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

	void rejected(int id, String qualified) throws Exception {
		promote(id).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_SIGNALS"))
				.andExpect(jsonPath("$.message").value("서로 다른 종류의 신호가 2종 이상 필요합니다. 현재 인정된 신호: " + qualified));
		assertThat(statusOf(id)).isEqualTo("CANDIDATE");
	}

	@Test
	void 만료된_공급_신호는_승격에_세지_않는다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "store:a", daysAgo(61));
		signal(id, "SUPPLY", "store:b", daysAgo(61));
		signal(id, "EXTERNAL_DEMAND", null);
		rejected(id, "외부 수요");
	}

	@Test
	void 유효기간_안의_공급_신호는_승격에_센다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "store:a", daysAgo(59));
		signal(id, "SUPPLY", "store:b", daysAgo(59));
		signal(id, "EXTERNAL_DEMAND", null);
		promote(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TRENDING"));
	}

	@Test
	void 같은_매장의_공급_신호를_반복해도_승격할_수_없다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "store:a", "https://example.com/1", daysAgo(3));
		signal(id, "SUPPLY", "store:a", "https://example.com/2", daysAgo(2));
		signal(id, "SUPPLY", "store:a", "https://example.com/3", daysAgo(1));
		signal(id, "EXTERNAL_DEMAND", null);
		rejected(id, "외부 수요");
	}

	@Test
	void 같은_게시물을_다시_인용한_공급_신호로는_승격할_수_없다() throws Exception {
		int id = menu();
		signal(id, "SUPPLY", "store:a", "https://blog.naver.com/x/1", daysAgo(2));
		signal(id, "SUPPLY", "store:b", "https://m.blog.naver.com/PostView.naver?blogId=x&logNo=1", daysAgo(1));
		signal(id, "EXTERNAL_DEMAND", null);
		rejected(id, "외부 수요");
	}

	@Test
	void 같은_집계_기간의_수요_신호는_종류_수를_늘리지_않는다() throws Exception {
		int id = menu();
		signal(id, "EXTERNAL_DEMAND", null);
		signal(id, "EXTERNAL_DEMAND", null);
		rejected(id, "외부 수요");
	}

	@Test
	void 시간이_지나_외부_수요가_만료되면_승격할_수_없다() throws Exception {
		int fresh = menu();
		int stale = menu("버터떡", "butter-tteok");
		for (int id : new int[] {fresh, stale}) {
			signal(id, "SUPPLY", "store:a");
			signal(id, "SUPPLY", "store:b");
			signal(id, "EXTERNAL_DEMAND", null);
		}
		promote(fresh).andExpect(status().isOk());
		clock.advance(Duration.ofDays(31));
		rejected(stale, "공급");
	}

	@Test
	void 식은_메뉴는_신호_없이도_다시_유행으로_올릴_수_있다() throws Exception {
		int id = menu();
		jdbc.update("update menus set status = 'FADING' where id = ?", id);
		promote(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TRENDING"));
	}
}
