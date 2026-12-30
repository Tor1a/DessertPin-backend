package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

class PublicReportApiTest extends IntegrationTest {

	private static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/604.1";

	/** 주소별 한도는 서버 메모리에 남으므로 테스트마다 다른 주소를 쓴다. */
	private static final AtomicInteger ADDRESS = new AtomicInteger();

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired JsonMapper json;
	@Autowired ReportService service;
	@Autowired MenuService menus;
	@Autowired AreaRepository areas;
	@Autowired PlaceQueryRepository places;

	final UUID visitor = UUID.randomUUID();
	final String address = "203.0.113." + ADDRESS.incrementAndGet();
	int area;
	int menu;
	UUID store;
	UUID seller;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.set(Instant.parse("2026-12-28T03:00:00Z"));
		area = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.503, 126.763);
		menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		PublicFixtures.menu(jdbc, "secret", "후보", "CANDIDATE");
		store = PublicFixtures.publicStore(jdbc, "나 가게", 37.503, 126.763, area);
		seller = PublicFixtures.publicStore(jdbc, "가 가게", 37.503, 126.763, area);
		PublicFixtures.sell(jdbc, seller, menu, null, "1 day");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private Map<String, Object> body(Object... pairs) {
		Map<String, Object> body = new LinkedHashMap<>(
				Map.of("visitorId", visitor, "kind", "NEW_STORE", "menuSlug", "meringue", "storeId", store));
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

	private Map<String, Object> named(String name, Object... pairs) {
		Map<String, Object> body = body("storeId", null, "storeName", name, "areaSlug", "sinjung");
		for (int i = 0; i < pairs.length; i += 2) {
			body.put((String) pairs[i], pairs[i + 1]);
		}
		return body;
	}

	private MockHttpServletRequestBuilder report(Map<String, Object> body) {
		return report(body, address);
	}

	private MockHttpServletRequestBuilder report(Map<String, Object> body, String from) {
		return post("/api/public/reports").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.USER_AGENT, BROWSER)
				.with(request -> {
					request.setRemoteAddr(from);
					return request;
				})
				.content(json.writeValueAsString(body));
	}

	private void accepted(MockHttpServletRequestBuilder request) throws Exception {
		mvc.perform(request).andExpect(status().isNoContent()).andExpect(content().string(""));
	}

	private void rejected(Map<String, Object> body) throws Exception {
		mvc.perform(report(body)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		assertThat(count()).isZero();
	}

	private int count() {
		return jdbc.queryForObject("select count(*) from reports", Integer.class);
	}

	private Map<String, Object> row() {
		return jdbc.queryForMap("select * from reports");
	}

	@Test
	void newStoreWithExistingStoreSaved() throws Exception {
		// 매장을 고르면 함께 온 이름·상권·링크는 버린다.
		accepted(report(body("storeName", "다른 이름", "areaSlug", "sinjung", "storeLink", "https://x.example")));

		assertThat(row()).containsEntry("kind", "NEW_STORE").containsEntry("menu_id", menu)
				.containsEntry("store_id", store).containsEntry("visitor_id", visitor)
				.containsEntry("status", "PENDING").containsEntry("store_name", null).containsEntry("area_id", null)
				.containsEntry("store_link", null).containsEntry("decided_at", null);
	}

	@Test
	void newStoreWithNameAndAreaSaved() throws Exception {
		accepted(report(named("  새 가게 ", "storeLink", "https://instagram.com/new", "seenOn", "2026-12-27",
				"evidenceUrl", "http://blog.example/1", "purchaseMode", "WALK_IN", "note", " 금토만 ")));

		assertThat(row()).containsEntry("store_id", null).containsEntry("store_name", "새 가게")
				.containsEntry("area_id", area).containsEntry("store_link", "https://instagram.com/new")
				.containsEntry("evidence_url", "http://blog.example/1").containsEntry("purchase_mode", "WALK_IN")
				.containsEntry("note", "금토만");
		assertThat(jdbc.queryForObject("select seen_on::text from reports", String.class)).isEqualTo("2026-12-27");
	}

	@Test
	void newStoreNeedsStoreOrNameAndArea() throws Exception {
		rejected(body("storeId", null));
		rejected(body("storeId", null, "storeName", "새 가게"));
		rejected(body("storeId", null, "areaSlug", "sinjung"));
		rejected(named(" \u200B "));
		rejected(named("새 가게", "areaSlug", "nowhere"));
	}

	@Test
	void storeThatIsNotPublicIs400() throws Exception {
		jdbc.update("update stores set is_published = false where id = ?", store);

		rejected(body());
		rejected(body("storeId", UUID.randomUUID()));
	}

	@Test
	void onlyPublicMenuAccepted() throws Exception {
		rejected(body("menuSlug", "secret"));
		rejected(body("menuSlug", "nothing"));
	}

	@Test
	void archivedMenuIs400() throws Exception {
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", menu);

		rejected(body());
		rejected(body("kind", "ENDED", "storeId", seller));
		rejected(named("새 가게"));
	}

	@Test
	void endedRequiresPublicOffering() throws Exception {
		rejected(body("kind", "ENDED", "storeId", null));
		rejected(body("kind", "ENDED"));
		rejected(body("kind", "ENDED", "storeId", UUID.randomUUID()));

		accepted(report(body("kind", "ENDED", "storeId", seller)));

		assertThat(row()).containsEntry("kind", "ENDED").containsEntry("store_id", seller);
	}

	@Test
	void newStoreForAlreadyPublicOfferingNotSaved() throws Exception {
		accepted(report(body("storeId", seller)));

		assertThat(count()).isZero();
	}

	@Test
	void changeReportSaved() throws Exception {
		// 프런트는 areaSlug도 함께 보낸다. 매장이 있는 제보에서는 버린다.
		accepted(report(body("kind", "CHANGE", "changeField", "PRICE", "storeId", seller, "areaSlug", "sinjung",
				"note", " 올랐어요 ", "evidenceUrl", "https://x.example/1")));

		assertThat(row()).containsEntry("kind", "CHANGE").containsEntry("change_field", "PRICE")
				.containsEntry("menu_id", menu).containsEntry("store_id", seller).containsEntry("area_id", null)
				.containsEntry("note", "올랐어요").containsEntry("evidence_url", "https://x.example/1");
	}

	@Test
	void changeRequiresStoreId() throws Exception {
		rejected(body("kind", "CHANGE", "changeField", "PRICE", "storeId", null));
		rejected(named("새 가게", "kind", "CHANGE", "changeField", "PRICE"));
		// 종료 제보처럼 지금 이 메뉴를 공개 판매하는 매장만 받는다.
		rejected(body("kind", "CHANGE", "changeField", "PRICE"));
		rejected(body("kind", "CHANGE", "changeField", "PRICE", "storeId", UUID.randomUUID()));
	}

	@Test
	void changeRequiresField() throws Exception {
		rejected(body("kind", "CHANGE", "storeId", seller));
		rejected(body("kind", "CHANGE", "storeId", seller, "changeField", "NAME"));
	}

	@Test
	void fieldOnlyForChange() throws Exception {
		rejected(body("changeField", "PRICE"));
		rejected(body("kind", "ENDED", "storeId", seller, "changeField", "PRICE"));
	}

	@Test
	void seenOnOutOfRangeIs400() throws Exception {
		rejected(body("seenOn", "2026-12-29"));
		rejected(body("seenOn", "2026-10-28"));
		rejected(body("seenOn", "not-a-date"));

		accepted(report(body("seenOn", "2026-10-29")));
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void seenOnUsesKoreanToday() throws Exception {
		clock.set(Instant.parse("2026-12-28T15:30:00Z")); // KST 12-29 00:30

		accepted(report(body("seenOn", "2026-12-29")));

		assertThat(count()).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = { "javascript:alert(1)", "data:text/html,x", "ftp://x.example", "//x.example", "https://",
			"https://x.example/a b", " https://x.example", "https://x.example\njavascript:1" })
	void nonHttpLinkIs400(String url) throws Exception {
		rejected(body("evidenceUrl", url));
		rejected(named("새 가게", "storeLink", url));
	}

	@Test
	void nulIs400() throws Exception {
		rejected(body("menuSlug", "a\u0000b"));
		rejected(body("note", "a\u0000b"));
		rejected(body("evidenceUrl", "https://x.example/\u0000"));
		rejected(named("새\u0000가게"));
		rejected(named("새 가게", "areaSlug", "a\u0000"));
		rejected(named("새 가게", "storeLink", "https://x.example/\u0000"));
	}

	@Test
	void oversizedAndMissingValuesAre400() throws Exception {
		rejected(body("visitorId", null));
		rejected(body("kind", null));
		rejected(body("kind", "CLOSED"));
		rejected(body("menuSlug", null));
		rejected(named("가".repeat(51)));
		rejected(named("새 가게", "storeLink", "https://x.example/" + "a".repeat(300)));
		rejected(body("evidenceUrl", "https://x.example/" + "a".repeat(500)));
		rejected(body("note", "a".repeat(201)));
		rejected(body("purchaseMode", "FREE"));
	}

	@Test
	void adminAndBotNotSaved() throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);

		accepted(report(body()).session(admin.session()));
		for (String userAgent : new String[] { "Mozilla/5.0 (compatible; Googlebot/2.1)", "SomeCRAWLER/1.0",
				"Baiduspider", "Google Web Preview" }) {
			accepted(post("/api/public/reports").contentType(MediaType.APPLICATION_JSON)
					.header(HttpHeaders.USER_AGENT, userAgent).content(json.writeValueAsString(body())));
		}

		assertThat(count()).isZero();
	}

	@Test
	void sameTargetWithin7DaysNotSaved() throws Exception {
		accepted(report(body()));
		clock.advance(Duration.ofDays(7).minusSeconds(1));
		accepted(report(body("note", "다시")));
		assertThat(count()).isEqualTo(1);

		clock.advance(Duration.ofSeconds(2));
		accepted(report(body()));
		assertThat(count()).isEqualTo(2);
	}

	@Test
	void differentKindMenuStoreOrVisitorIsSeparate() throws Exception {
		int cookie = PublicFixtures.menu(jdbc, "cookie", "쿠키", "STEADY");
		PublicFixtures.sell(jdbc, store, cookie, null, "1 day");

		accepted(report(body()));
		accepted(report(body("kind", "ENDED", "storeId", seller)));
		accepted(report(body("kind", "ENDED", "menuSlug", "cookie")));
		accepted(report(named("새 가게")));
		accepted(report(body("visitorId", UUID.randomUUID())));

		assertThat(count()).isEqualTo(5);
	}

	@Test
	void sameStoreNameVariantIsDuplicate() throws Exception {
		accepted(report(named("Sweet Cafe 머랭")));
		accepted(report(named(" sweetcafe머랭 ")));
		accepted(report(named("SWEET\u3000CAFE\u00A0머랭")));
		accepted(report(named("Ｓweet Cafe 머랭")));

		assertThat(count()).isEqualTo(1);
	}

	@Test
	void sixthReportIn24hNotSaved() throws Exception {
		for (int i = 1; i <= 6; i++) {
			accepted(report(named("가게" + i)));
		}
		assertThat(count()).isEqualTo(5);

		clock.advance(Duration.ofHours(24).plusSeconds(1));
		accepted(report(named("가게6")));
		assertThat(count()).isEqualTo(6);
	}

	@Test
	void addressLimit10PerHour() throws Exception {
		for (int i = 1; i <= 11; i++) {
			accepted(report(body("visitorId", UUID.randomUUID())));
		}
		assertThat(count()).isEqualTo(10);

		accepted(report(body("visitorId", UUID.randomUUID()), "198.51.100.1"));
		assertThat(count()).isEqualTo(11);

		clock.advance(Duration.ofMinutes(59));
		accepted(report(body("visitorId", UUID.randomUUID())));
		assertThat(count()).isEqualTo(11);

		clock.advance(Duration.ofMinutes(1));
		accepted(report(body("visitorId", UUID.randomUUID())));
		assertThat(count()).isEqualTo(12);
	}

	@Test
	void forwardedForFromProxyIsCountedPerClient() throws Exception {
		for (int i = 1; i <= 11; i++) {
			accepted(report(body("visitorId", UUID.randomUUID()), "127.0.0.1")
					.header("X-Forwarded-For", "198.51.100.200"));
		}
		accepted(report(body("visitorId", UUID.randomUUID()), "127.0.0.1")
				.header("X-Forwarded-For", "198.51.100.201"));

		assertThat(count()).isEqualTo(11);
	}

	@Test
	void forgedForwardedForEntriesShareOneLimit() throws Exception {
		for (int i = 1; i <= 11; i++) {
			accepted(report(body("visitorId", UUID.randomUUID()), "127.0.0.1")
					.header("X-Forwarded-For", "192.0.2." + i + ", 198.51.100.210"));
		}
		assertThat(count()).isEqualTo(10);

		// 프록시가 값을 새 헤더 줄로 덧붙여도 마지막 값을 쓴다.
		accepted(report(body("visitorId", UUID.randomUUID()), "127.0.0.1")
				.header("X-Forwarded-For", "192.0.2.99").header("X-Forwarded-For", "198.51.100.210"));
		assertThat(count()).isEqualTo(10);
	}

	@ParameterizedTest
	@ValueSource(strings = { "\n", "\r", "\t", "\u0001", "\u007F", "\u0085", "\u200B", "\u200D", "\u202E", "\u2066",
			"\uFEFF" })
	void controlAndFormatCharactersAre400(String character) throws Exception {
		rejected(named("새" + character + "가게"));
		rejected(named("새 가게" + character));
		rejected(body("note", "메모" + character + "입니다"));
		rejected(body("evidenceUrl", "https://x.example/a" + character + "b"));
		rejected(body("evidenceUrl", "https://x" + character + ".example"));
		rejected(named("새 가게", "storeLink", "https://x.example/" + character));
	}

	@ParameterizedTest
	@ValueSource(strings = { "\u00A0", "\u3000", "\u2028" })
	void unicodeSpaceInLinkIs400(String space) throws Exception {
		rejected(body("evidenceUrl", "https://x.example/a" + space + "b"));
		rejected(named("새 가게", "storeLink", "https://x.example/" + space));
	}

	@Test
	void globalCapNotSaved() {
		ReportService capped = new ReportService(jdbc, clock, menus, areas, places, 2);
		ReportRequest first = request(visitor);

		capped.record(first, false, BROWSER, "a");
		capped.record(first, false, BROWSER, "a"); // 중복은 한도를 쓰지 않는다
		capped.record(request(UUID.randomUUID()), false, BROWSER, "b");
		capped.record(request(UUID.randomUUID()), false, BROWSER, "c");
		assertThat(count()).isEqualTo(2);

		clock.advance(Duration.ofHours(1));
		capped.record(request(UUID.randomUUID()), false, BROWSER, "d");
		assertThat(count()).isEqualTo(3);
	}

	private ReportRequest request(UUID visitorId) {
		return new ReportRequest(visitorId, ReportKind.NEW_STORE, "meringue", store, null, null, null, null, null,
				null, null, null);
	}

	@Test
	void simultaneousSameReportsAreStoredOnce() throws Exception {
		ReportRequest request = request(visitor);
		Callable<Void> call = () -> {
			service.record(request, false, BROWSER, address);
			return null;
		};
		try (var pool = Executors.newFixedThreadPool(8)) {
			for (var result : pool.invokeAll(IntStream.range(0, 40).mapToObj(i -> call).toList())) {
				result.get();
			}
		}

		assertThat(count()).isEqualTo(1);
	}

	@Test
	void noCsrfNeeded() throws Exception {
		accepted(report(body()));

		assertThat(count()).isEqualTo(1);
		mvc.perform(post("/api/public/menus").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void reportChangesNoPublicData() throws Exception {
		accepted(report(body("kind", "ENDED", "storeId", seller)));
		accepted(report(body()));

		assertThat(places.sellsPublicly(menu, seller)).isTrue();
		assertThat(places.sellsPublicly(menu, store)).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from store_rechecks", Integer.class)).isZero();
	}

	@Test
	void areaWithOnlyNamedReportsCanStillBeDeleted() throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);
		int empty = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		accepted(report(named("새 가게", "areaSlug", "sangdong")));

		mvc.perform(admin.auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/admin/areas/" + empty))).andExpect(status().isNoContent());

		assertThat(row()).containsEntry("area_id", null).containsEntry("store_name", "새 가게");
	}

	@Test
	void publicAreaStoresList() throws Exception {
		int other = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		PublicFixtures.publicStore(jdbc, "다른 동네", 37.505, 126.753, other);
		for (String change : new String[] { "is_published = false", "status = 'CLOSED'", "store_type = 'CONVENIENCE'" }) {
			UUID hidden = PublicFixtures.publicStore(jdbc, "숨김", 37.503, 126.763, area);
			jdbc.update("update stores set " + change + " where id = ?", hidden);
		}

		mvc.perform(get("/api/public/areas/sinjung/stores")).andExpect(status().isOk())
				.andExpect(content().json(json.writeValueAsString(java.util.List.of(
						Map.of("id", seller, "name", "가 가게"), Map.of("id", store, "name", "나 가게"))),
						org.springframework.test.json.JsonCompareMode.STRICT));
		mvc.perform(get("/api/public/areas/nowhere/stores")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("AREA_NOT_FOUND"));
	}
}
