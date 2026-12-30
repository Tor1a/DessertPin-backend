package com.dessertpin.trend;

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
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.StubSearchTrendSource;
import com.dessertpin.trend.TrendSourceException.Reason;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuTrendApiTest extends IntegrationTest {

	static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	StubSearchTrendSource stub;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		stub.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
	}

	@AfterEach
	void 되돌린다() {
		clock.reset();
		stub.reset();
	}

	int menu(String name, String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}")).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.id");
	}

	ResultActions refresh(int id) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/menus/" + id + "/trend/refresh")));
	}

	ResultActions detail(int id) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + id)));
	}

	static List<DailyRatio> risingSeries() {
		List<DailyRatio> list = new ArrayList<>();
		LocalDate start = LocalDate.of(2026, 10, 26);
		for (int i = 0; i < 56; i++) {
			list.add(new DailyRatio(start.plusDays(i), i < 49 ? 10 : 40));
		}
		return list;
	}

	@Test
	void 로그인_없이_401() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		var csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(post("/api/admin/menus/" + id + "/trend/refresh").cookie(csrf).header("X-XSRF-TOKEN",
				csrf.getValue())).andExpect(status().isUnauthorized());
	}

	@Test
	void CSRF_없이_403() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		mvc.perform(post("/api/admin/menus/" + id + "/trend/refresh").session(admin.session()))
				.andExpect(status().isForbidden());
	}

	@Test
	void 조회하면_결과를_돌려주고_상세에도_나온다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(risingSeries());

		refresh(id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.source").value("naver-datalab"))
				.andExpect(jsonPath("$.fetchedAt").value("2026-12-21T00:00:00Z"))
				.andExpect(jsonPath("$.startDate").value("2026-10-26"))
				.andExpect(jsonPath("$.endDate").value("2026-12-20"))
				.andExpect(jsonPath("$.recentAvg").value(40.0))
				.andExpect(jsonPath("$.baselineAvg").value(10.0))
				.andExpect(jsonPath("$.riseRatio").value(4.0))
				.andExpect(jsonPath("$.rising").value(true))
				.andExpect(jsonPath("$.weeklyAverages.length()").value(8))
				.andExpect(jsonPath("$.keywords[0]").value("두쫀쿠"))
				.andExpect(jsonPath("$.signalRecorded").value(true));

		detail(id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.trend.weeklyAverages.length()").value(8))
				.andExpect(jsonPath("$.trend.rising").value(true))
				.andExpect(jsonPath("$.trend.signalRecorded").value(false))
				.andExpect(jsonPath("$.signals.length()").value(1));
	}

	@Test
	void 조회_전_상세의_trend는_null() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		detail(id).andExpect(status().isOk()).andExpect(jsonPath("$.trend").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void 키가_없으면_503_TREND_SOURCE_UNAVAILABLE() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.setAvailable(false);
		refresh(id).andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.code").value("TREND_SOURCE_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").value("검색 추이 API 키가 설정되지 않았습니다."));
	}

	@Test
	void 한도_초과면_503_TREND_RATE_LIMITED() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willFail(Reason.RATE_LIMITED);
		refresh(id).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("TREND_RATE_LIMITED"))
				.andExpect(jsonPath("$.message").value("검색 추이 호출 한도를 넘었습니다. 내일 다시 시도하세요."));
	}

	@Test
	void 일별_한도_초과도_503_TREND_RATE_LIMITED() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willFail(Reason.DAILY_QUOTA);
		refresh(id).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("TREND_RATE_LIMITED"));
	}

	@Test
	void 키가_틀리면_503_TREND_SOURCE_AUTH_FAILED() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willFail(Reason.AUTH_FAILED);
		refresh(id).andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.code").value("TREND_SOURCE_AUTH_FAILED"))
				.andExpect(jsonPath("$.message").value("검색 추이 API 키가 올바르지 않습니다. 키를 확인하세요."));
	}

	@Test
	void 출처_오류면_502_TREND_SOURCE_FAILED() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willFail(Reason.FAILED);
		refresh(id).andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("TREND_SOURCE_FAILED"))
				.andExpect(jsonPath("$.message").value("검색 추이를 가져오지 못했습니다. 잠시 뒤 다시 시도하세요."));
	}

	@Test
	void 없는_메뉴면_404() throws Exception {
		refresh(9999).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void 공개_API에는_검색_추이_원자료가_없다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(risingSeries());
		refresh(id).andExpect(status().isOk());
		jdbc.update("update menus set status = 'TRENDING', trending_at = now() where id = ?", id);

		String list = mvc.perform(get("/api/public/menus")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
		String one = mvc.perform(get("/api/public/menus/dujjonku")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
		assertThat(list).contains("두쫀쿠");
		assertThat(one).contains("두쫀쿠");
		var mapper = new tools.jackson.databind.json.JsonMapper();
		assertThat(jsonKeys(mapper.readTree(list))).doesNotContain("trend", "riseRatio", "weeklyAverages");
		// 단건의 유행 근거는 최근·직전 평균과 배수까지만 싣고, 주간 값·검색어는 싣지 않는다.
		assertThat(jsonKeys(mapper.readTree(one))).doesNotContain("trend", "weeklyAverages", "keywords");
	}

	@Test
	void 후보_메뉴를_지우면_검색_추이도_지워진다() throws Exception {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(risingSeries());
		refresh(id).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select count(*) from menu_trend_snapshots", Integer.class)).isEqualTo(1);

		mvc.perform(admin.auth(delete("/api/admin/menus/" + id))).andExpect(status().isNoContent());

		assertThat(jdbc.queryForObject("select count(*) from menu_trend_snapshots", Integer.class)).isZero();
	}

	static java.util.Set<String> jsonKeys(tools.jackson.databind.JsonNode node) {
		java.util.Set<String> keys = new java.util.HashSet<>();
		if (node.isObject()) {
			node.properties().forEach(e -> {
				keys.add(e.getKey());
				keys.addAll(jsonKeys(e.getValue()));
			});
		}
		else if (node.isArray()) {
			node.forEach(child -> keys.addAll(jsonKeys(child)));
		}
		return keys;
	}
}
