package com.dessertpin.menu;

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
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuStatusReasonApiTest extends IntegrationTest {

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

	int menu(String status) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		int id = com.jayway.jsonpath.JsonPath.read(json, "$.id");
		if (!"CANDIDATE".equals(status)) {
			jdbc.update("update menus set status = ? where id = ?", status, id);
		}
		revalidator.reset();
		return id;
	}

	ResultActions changeStatus(int id, String body) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + id + "/status"))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	ResultActions changeReason(int id, String body) throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + id + "/status-reason"))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	ResultActions detail(int id) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + id))).andExpect(status().isOk());
	}

	/** 최신 기록이 앞에 온다. */
	List<Map<String, Object>> changes(int id) {
		return jdbc.queryForList("select c.from_status, c.to_status, c.public_reason,"
				+ " c.changed_at = m.status_changed_at as same_time"
				+ " from menu_status_changes c join menus m on m.id = c.menu_id"
				+ " where c.menu_id = ? order by c.changed_at desc, c.id desc", id);
	}

	@Test
	void 단계를_바꾸면_기록이_남는다() throws Exception {
		int id = menu("TRENDING");
		changeStatus(id, "{\"status\":\"STEADY\",\"publicReason\":\" 판매처가 늘었어요 \"}").andExpect(status().isOk());
		assertThat(changes(id)).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("from_status", "TRENDING").containsEntry("to_status", "STEADY")
				.containsEntry("public_reason", "판매처가 늘었어요").containsEntry("same_time", true));
		detail(id).andExpect(jsonPath("$.statusReason").value("판매처가 늘었어요"));
	}

	@Test
	void 후보를_승격해도_기록이_남는다() throws Exception {
		int id = menu("CANDIDATE");
		for (String[] signal : new String[][] {{"EXTERNAL_DEMAND", null}, {"SUPPLY", "cafe.a"}, {"SUPPLY", "cafe.b"}}) {
			jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, observed_at)"
					+ " values (?, ?, ?, now())", id, signal[0], signal[1]);
		}
		changeStatus(id, "{\"status\":\"TRENDING\"}").andExpect(status().isOk());
		assertThat(changes(id)).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("from_status", "CANDIDATE").containsEntry("to_status", "TRENDING")
				.containsEntry("public_reason", null).containsEntry("same_time", true));
	}

	@Test
	void 사유_없이_바꾸면_이전_사유가_따라붙지_않는다() throws Exception {
		int id = menu("TRENDING");
		changeStatus(id, "{\"status\":\"STEADY\",\"publicReason\":\"판매처가 늘었어요\"}").andExpect(status().isOk());
		changeStatus(id, "{\"status\":\"FADING\"}").andExpect(status().isOk());
		detail(id).andExpect(jsonPath("$.statusReason").value((Object) null));
		assertThat(changes(id)).hasSize(2);
	}

	@Test
	void 사유_101자는_400() throws Exception {
		int id = menu("TRENDING");
		String tooLong = "가".repeat(101);
		changeStatus(id, "{\"status\":\"STEADY\",\"publicReason\":\"" + tooLong + "\"}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		changeReason(id, "{\"publicReason\":\"" + tooLong + "\"}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		assertThat(changes(id)).isEmpty();
		changeReason(id, "{\"publicReason\":\" " + "가".repeat(100) + " \"}").andExpect(status().isOk());
	}

	@Test
	void 사유만_고친다() throws Exception {
		int id = menu("TRENDING");
		changeStatus(id, "{\"status\":\"STEADY\",\"publicReason\":\"A\"}").andExpect(status().isOk());
		changeReason(id, "{\"publicReason\":\" B \"}")
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.status").value("STEADY"));
		assertThat(changes(id)).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("from_status", "TRENDING").containsEntry("public_reason", "B")
				.containsEntry("same_time", true));
		changeReason(id, "{\"publicReason\":\"\"}").andExpect(status().isOk());
		assertThat(changes(id)).singleElement().satisfies(row -> assertThat(row).containsEntry("public_reason", null));
		detail(id).andExpect(jsonPath("$.statusReason").value((Object) null));
	}

	@Test
	void 기록이_없는_메뉴에_사유만_달면_현재_단계로_행을_만든다() throws Exception {
		int id = menu("TRENDING");
		changeReason(id, "{\"publicReason\":\"방송에 나왔어요\"}").andExpect(status().isOk());
		assertThat(changes(id)).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("from_status", "TRENDING").containsEntry("to_status", "TRENDING")
				.containsEntry("public_reason", "방송에 나왔어요").containsEntry("same_time", true));
		detail(id).andExpect(jsonPath("$.statusReason").value("방송에 나왔어요"));
	}

	@Test
	void 후보_메뉴의_사유_수정은_400() throws Exception {
		int id = menu("CANDIDATE");
		changeReason(id, "{\"publicReason\":\"A\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.message").value("후보 메뉴에는 공개 사유를 달 수 없습니다"));
		assertThat(changes(id)).isEmpty();
		assertThat(revalidator.calls()).isEmpty();
		changeReason(999_999, "{\"publicReason\":\"A\"}").andExpect(status().isNotFound());
	}

	@Test
	void 사유_수정은_재검증한다() throws Exception {
		int id = menu("STEADY");
		changeReason(id, "{\"publicReason\":\"A\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/", "/menus/dujjonku");
		changeReason(id, "{\"publicReason\":\"A\"}").andExpect(status().isOk());
		assertThat(revalidator.calls()).hasSize(1);
	}
}
