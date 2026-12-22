package com.dessertpin.area;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

class AreaApiTest extends IntegrationTest {

	static final String SINJUNG = "{\"slug\":\"sinjung\",\"name\":\"신정\",\"centerLat\":37.52,\"centerLng\":126.84}";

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

	ResultActions create(String body) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/areas")).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void 로그인_없이는_401() throws Exception {
		mvc.perform(get("/api/admin/areas")).andExpect(status().isUnauthorized());
		var csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(post("/api/admin/areas").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(SINJUNG))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 상권을_등록하고_목록에서_본다() throws Exception {
		create(SINJUNG).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.slug").value("sinjung"))
				.andExpect(jsonPath("$.name").value("신정"))
				.andExpect(jsonPath("$.centerLat").value(37.52))
				.andExpect(jsonPath("$.centerLng").value(126.84));
		mvc.perform(admin.auth(get("/api/admin/areas"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].slug").value("sinjung"));
	}

	@Test
	void 같은_slug는_409_DUPLICATE_AREA() throws Exception {
		create(SINJUNG).andExpect(status().isCreated());
		create(SINJUNG.replace("신정", "다른")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_AREA"));
	}

	@Test
	void 위도가_범위를_벗어나면_400() throws Exception {
		create(SINJUNG.replace("37.52", "91")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		create(SINJUNG.replace("126.84", "181")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		create(SINJUNG.replace("sinjung", "Bad_Slug")).andExpect(status().isBadRequest());
	}

	@Test
	void 이름은_공백을_뺀_80자까지_허용하고_81자는_400() throws Exception {
		create(SINJUNG.replace("신정", "가".repeat(80))).andExpect(status().isCreated());
		create(SINJUNG.replace("sinjung", "other").replace("신정", "가".repeat(81)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 예약어_slug는_400이고_저장하지_않는다() throws Exception {
		for (String slug : new String[] {"admin", "api", "internal", "menus", "search", "explore"}) {
			create(SINJUNG.replace("sinjung", slug)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		assertThat(jdbc.queryForObject("select count(*) from areas", Integer.class)).isZero();
	}
}
