package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.area.AreaRepository;
import com.dessertpin.menu.MenuService;
import com.dessertpin.place.PlaceQueryRepository;
import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

class AreaRequestApiTest extends IntegrationTest {

	private static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/604.1";

	/** 주소별 한도는 서버 메모리에 남으므로 테스트마다 다른 주소를 쓴다. */
	private static final AtomicInteger ADDRESS = new AtomicInteger();

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired JsonMapper json;
	@Autowired MenuService menus;
	@Autowired AreaRepository areas;
	@Autowired PlaceQueryRepository places;

	final UUID visitor = UUID.randomUUID();
	final String address = "198.18.0." + ADDRESS.incrementAndGet();
	int area;
	int menu;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.set(Instant.parse("2026-12-28T03:00:00Z"));
		area = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.503, 126.763);
		menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private Map<String, Object> body(Object... pairs) {
		Map<String, Object> body = new LinkedHashMap<>(
				Map.of("visitorId", visitor, "areaSlug", "sinjung", "menuSlug", "meringue"));
		for (int i = 0; i < pairs.length; i += 2) {
			if (pairs[i + 1] == null) {
				body.remove((String) pairs[i]);
			}
			else {
				body.put((String) pairs[i], pairs[i + 1]);
			}
		}
		return body;
	}

	private MockHttpServletRequestBuilder request(Map<String, Object> body) {
		return request(body, address);
	}

	private MockHttpServletRequestBuilder request(Map<String, Object> body, String from) {
		return post("/api/public/area-requests").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.USER_AGENT, BROWSER)
				.with(r -> {
					r.setRemoteAddr(from);
					return r;
				})
				.content(json.writeValueAsString(body));
	}

	private void accepted(MockHttpServletRequestBuilder request) throws Exception {
		mvc.perform(request).andExpect(status().isNoContent()).andExpect(content().string(""));
	}

	private int count() {
		return jdbc.queryForObject("select count(*) from area_requests", Integer.class);
	}

	@Test
	void savesWhenNoPublicStores() throws Exception {
		// 다른 상권의 판매처와 이 상권의 비공개 판매처는 세지 않는다.
		int other = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		PublicFixtures.sell(jdbc, PublicFixtures.publicStore(jdbc, "옆 동네", 37.505, 126.753, other), menu, null,
				"1 day");
		UUID hidden = PublicFixtures.publicStore(jdbc, "숨김", 37.503, 126.763, area);
		PublicFixtures.sell(jdbc, hidden, menu, null, "1 day");
		jdbc.update("update stores set is_published = false where id = ?", hidden);

		accepted(request(body()));

		assertThat(jdbc.queryForMap("select * from area_requests")).containsEntry("area_id", area)
				.containsEntry("menu_id", menu).containsEntry("visitor_id", visitor);
		assertThat(jdbc.queryForObject("select created_at = ? from area_requests", Boolean.class,
				clock.instant().atOffset(java.time.ZoneOffset.UTC))).isTrue();
	}

	@Test
	void requestIgnoredWhenStoresExist() throws Exception {
		PublicFixtures.sell(jdbc, PublicFixtures.publicStore(jdbc, "가게", 37.503, 126.763, area), menu, null, "1 day");

		accepted(request(body()));

		assertThat(count()).isZero();
	}

	@Test
	void sameVisitorOncePer30Days() throws Exception {
		PublicFixtures.menu(jdbc, "cookie", "쿠키", "STEADY");
		PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);

		accepted(request(body()));
		clock.advance(Duration.ofDays(30).minusSeconds(1));
		accepted(request(body()));
		assertThat(count()).isEqualTo(1);

		// 다른 메뉴, 다른 상권, 다른 방문자는 따로 센다.
		accepted(request(body("menuSlug", "cookie")));
		accepted(request(body("areaSlug", "sangdong")));
		accepted(request(body("visitorId", UUID.randomUUID())));
		assertThat(count()).isEqualTo(4);

		clock.advance(Duration.ofSeconds(1));
		accepted(request(body()));
		assertThat(count()).isEqualTo(5);
	}

	@Test
	void visitorDailyCap10() throws Exception {
		for (int i = 1; i <= 11; i++) {
			PublicFixtures.menu(jdbc, "m" + i, "메뉴" + i, "STEADY");
		}
		for (int i = 1; i <= 10; i++) {
			accepted(request(body("menuSlug", "m" + i)));
		}
		assertThat(count()).isEqualTo(10);

		// 주소 한도와 구분되게 다른 주소에서 보낸다.
		accepted(request(body("menuSlug", "m11"), "198.18.1.1"));
		assertThat(count()).isEqualTo(10);

		clock.advance(Duration.ofHours(24));
		accepted(request(body("menuSlug", "m11")));
		assertThat(count()).isEqualTo(11);
	}

	@Test
	void addressHourlyCap10() throws Exception {
		for (int i = 1; i <= 11; i++) {
			accepted(request(body("visitorId", UUID.randomUUID()), "127.0.0.1")
					.header("X-Forwarded-For", "192.0.2." + i + ", 198.18.2.1"));
		}
		assertThat(count()).isEqualTo(10);

		accepted(request(body("visitorId", UUID.randomUUID()), "127.0.0.1")
				.header("X-Forwarded-For", "198.18.2.2"));
		assertThat(count()).isEqualTo(11);

		clock.advance(Duration.ofHours(1));
		accepted(request(body("visitorId", UUID.randomUUID()), "127.0.0.1")
				.header("X-Forwarded-For", "198.18.2.1"));
		assertThat(count()).isEqualTo(12);
	}

	@Test
	void globalCapNotSaved() {
		AreaRequestService capped = new AreaRequestService(jdbc, clock, menus, areas, places, 2);

		for (String from : new String[] { "a", "b", "c" }) {
			capped.record(new AreaRequest(UUID.randomUUID(), "sinjung", "meringue"), false, BROWSER, from);
		}
		assertThat(count()).isEqualTo(2);

		clock.advance(Duration.ofHours(1));
		capped.record(new AreaRequest(UUID.randomUUID(), "sinjung", "meringue"), false, BROWSER, "d");
		assertThat(count()).isEqualTo(3);
	}

	@Test
	void botAndAdminNotSaved() throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);

		accepted(request(body()).session(admin.session()));
		accepted(post("/api/public/area-requests").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (compatible; Googlebot/2.1)")
				.content(json.writeValueAsString(body())));

		assertThat(count()).isZero();
	}

	@Test
	void unknownAreaOrMenuIgnored() throws Exception {
		PublicFixtures.menu(jdbc, "secret", "후보", "CANDIDATE");

		accepted(request(body("areaSlug", "nowhere")));
		accepted(request(body("menuSlug", "nothing")));
		accepted(request(body("menuSlug", "secret")));

		assertThat(count()).isZero();
	}

	@Test
	void archivedMenuIgnored() throws Exception {
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", menu);

		accepted(request(body()));

		assertThat(count()).isZero();
	}

	@Test
	void badBody400() throws Exception {
		for (Map<String, Object> bad : java.util.List.of(body("visitorId", null), body("visitorId", "x"),
				body("areaSlug", null), body("areaSlug", " "), body("menuSlug", null), body("menuSlug", ""),
				body("areaSlug", "a".repeat(101)), body("menuSlug", "a".repeat(101)), body("areaSlug", "a\u0000"),
				body("menuSlug", "a\u0000"))) {
			mvc.perform(request(bad)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}

		assertThat(count()).isZero();
	}

	@Test
	void csrfNotRequired() throws Exception {
		accepted(request(body()));

		assertThat(count()).isEqualTo(1);
		mvc.perform(post("/api/public/area-requests/x").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isForbidden());
	}
}
