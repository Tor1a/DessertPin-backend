package com.dessertpin.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

class UsageEventApiTest extends IntegrationTest {

	private static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/604.1";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired JsonMapper json;
	@Autowired UsageEventService service;
	@Autowired MenuService menus;
	@Autowired AreaRepository areas;
	@Autowired PlaceQueryRepository places;

	final UUID visitor = UUID.randomUUID();
	int area;
	int menu;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.set(Instant.parse("2026-12-28T03:00:00Z"));
		area = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.503, 126.763);
		menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		PublicFixtures.menu(jdbc, "secret", "후보", "CANDIDATE");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private Map<String, Object> body(Object... pairs) {
		Map<String, Object> body = new java.util.LinkedHashMap<>(
				Map.of("visitorId", visitor, "type", "MENU_VIEW", "menuSlug", "meringue"));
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

	private MockHttpServletRequestBuilder event(Map<String, Object> body) {
		return post("/api/public/events").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.USER_AGENT, BROWSER)
				.content(json.writeValueAsString(body));
	}

	private void accepted(MockHttpServletRequestBuilder request) throws Exception {
		mvc.perform(request).andExpect(status().isNoContent()).andExpect(content().string(""));
	}

	private void rejected(Map<String, Object> body) throws Exception {
		mvc.perform(event(body)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		assertThat(count()).isZero();
	}

	private int count() {
		return jdbc.queryForObject("select count(*) from usage_events", Integer.class);
	}

	private Map<String, Object> row() {
		return jdbc.queryForMap("select * from usage_events");
	}

	private UUID store() {
		return PublicFixtures.publicStore(jdbc, "가게", 37.503, 126.763, area);
	}

	/** 머랭을 공개 판매 중인 매장. */
	private UUID seller() {
		UUID storeId = store();
		PublicFixtures.sell(jdbc, storeId, menu, null, "1 day");
		return storeId;
	}

	@Test
	void menuViewIsStored() throws Exception {
		accepted(event(body()));

		assertThat(row()).containsEntry("visitor_id", visitor).containsEntry("event_type", "MENU_VIEW")
				.containsEntry("menu_id", menu).containsEntry("area_id", null).containsEntry("store_id", null)
				.containsEntry("public_store_count", null);
		assertThat(jdbc.queryForObject("select created_at = ?::timestamptz from usage_events", Boolean.class,
				"2026-12-28T03:00:00Z")).isTrue();
	}

	@Test
	void candidateOrUnknownMenuReturnsSame204AndStoresNothing() throws Exception {
		accepted(event(body("menuSlug", "secret")));
		accepted(event(body("menuSlug", "nothing")));

		assertThat(count()).isZero();
	}

	@Test
	void unknownAreaOrStoreStoresNothing() throws Exception {
		accepted(event(body("type", "AREA_MENU_VIEW", "areaSlug", "nowhere")));
		accepted(event(body("type", "ORDER_CLICK", "storeId", UUID.randomUUID())));
		accepted(event(body("type", "ORDER_CLICK", "storeId", seller(), "areaSlug", "nowhere")));

		assertThat(count()).isZero();
	}

	@Test
	void unstorableSlugStillReturns204() throws Exception {
		accepted(event(body("menuSlug", "a\u0000b")));

		assertThat(count()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "DIRECTIONS_CLICK", "ORDER_CLICK", "INSTAGRAM_CLICK" })
	void clickIsStoredWithStoreAndArea(String type) throws Exception {
		UUID storeId = seller();

		accepted(event(body("type", type, "storeId", storeId, "areaSlug", "sinjung")));

		assertThat(row()).containsEntry("event_type", type).containsEntry("store_id", storeId)
				.containsEntry("area_id", area).containsEntry("public_store_count", null);
	}

	@Test
	void menuViewIgnoresAreaAndStore() throws Exception {
		accepted(event(body()));
		accepted(event(body("areaSlug", "sinjung", "storeId", store())));

		assertThat(row()).containsEntry("area_id", null).containsEntry("store_id", null);
	}

	@Test
	void clickForStoreNotPubliclySellingMenuStoresNothing() throws Exception {
		int cookie = PublicFixtures.menu(jdbc, "cookie", "쿠키", "STEADY");
		UUID sellsOther = store();
		PublicFixtures.sell(jdbc, sellsOther, cookie, null, "1 day");
		UUID unpublished = seller();
		jdbc.update("update stores set is_published = false where id = ?", unpublished);

		for (UUID storeId : List.of(store(), sellsOther, unpublished)) {
			accepted(event(body("type", "DIRECTIONS_CLICK", "storeId", storeId)));
		}

		assertThat(count()).isZero();
	}

	@Test
	void eventsOverHourlyCapAreNotStored() {
		UsageEventService capped = new UsageEventService(jdbc, clock, menus, areas, places, 2);
		UsageEventRequest first = menuView(visitor);

		capped.record(first, false, BROWSER);
		capped.record(first, false, BROWSER); // 중복은 한도를 쓰지 않는다
		capped.record(menuView(UUID.randomUUID()), false, BROWSER);
		capped.record(menuView(UUID.randomUUID()), false, BROWSER);
		assertThat(count()).isEqualTo(2);

		clock.advance(Duration.ofHours(1));
		capped.record(menuView(UUID.randomUUID()), false, BROWSER);
		assertThat(count()).isEqualTo(3);
	}

	private static UsageEventRequest menuView(UUID visitorId) {
		return new UsageEventRequest(visitorId, UsageEventType.MENU_VIEW, "meringue", null, null, null);
	}

	@Test
	void sameEventWithin30MinutesIsStoredOnce() throws Exception {
		accepted(event(body()));
		clock.advance(Duration.ofMinutes(29));
		accepted(event(body()));

		assertThat(count()).isEqualTo(1);
	}

	@Test
	void after30MinutesStoredAgain() throws Exception {
		accepted(event(body()));
		clock.advance(Duration.ofMinutes(30).plusSeconds(1));
		accepted(event(body()));

		assertThat(count()).isEqualTo(2);
	}

	@Test
	void differentCombinationIsStoredSeparately() throws Exception {
		PublicFixtures.menu(jdbc, "cookie", "쿠키", "STEADY");
		PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		UUID first = seller();
		UUID second = seller();

		accepted(event(body()));
		accepted(event(body("visitorId", UUID.randomUUID())));
		accepted(event(body("menuSlug", "cookie")));
		accepted(event(body("type", "AREA_MENU_VIEW", "areaSlug", "sinjung")));
		accepted(event(body("type", "AREA_MENU_VIEW", "areaSlug", "sangdong")));
		accepted(event(body("type", "ORDER_CLICK", "storeId", first)));
		accepted(event(body("type", "ORDER_CLICK", "storeId", second)));

		assertThat(count()).isEqualTo(7);
	}

	@Test
	void simultaneousSameEventsAreStoredOnce() throws Exception {
		UsageEventRequest request = new UsageEventRequest(visitor, UsageEventType.MENU_VIEW, "meringue", null, null,
				null);
		Callable<Void> call = () -> {
			service.record(request, false, BROWSER);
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
	void adminSessionIsNotStored() throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);

		accepted(event(body()).session(admin.session()));

		assertThat(count()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Mozilla/5.0 (compatible; Googlebot/2.1)", "SomeCRAWLER/1.0", "Baiduspider",
			"Mozilla/5.0 Google Web Preview" })
	void botUserAgentIsNotStored(String userAgent) throws Exception {
		accepted(post("/api/public/events").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.USER_AGENT, userAgent).content(json.writeValueAsString(body())));

		assertThat(count()).isZero();
	}

	@Test
	void areaMenuViewStoresServerComputedStoreCount() throws Exception {
		accepted(event(body("type", "AREA_MENU_VIEW", "areaSlug", "sinjung", "publicStoreCount", 5)));

		assertThat(row()).containsEntry("area_id", area).containsEntry("public_store_count", 0);
	}

	@Test
	void storeCountMatchesPublicAreaPage() throws Exception {
		int other = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		UUID shown = store();
		PublicFixtures.sell(jdbc, shown, menu, null, "1 day");
		PublicFixtures.sell(jdbc, shown, menu, "딸기", "1 day");
		UUID unpublished = store();
		PublicFixtures.sell(jdbc, unpublished, menu, null, "1 day");
		jdbc.update("update stores set is_published = false where id = ?", unpublished);
		UUID elsewhere = PublicFixtures.publicStore(jdbc, "다른 동네", 37.505, 126.753, other);
		PublicFixtures.sell(jdbc, elsewhere, menu, null, "1 day");

		accepted(event(body("type", "AREA_MENU_VIEW", "areaSlug", "sinjung")));

		assertThat(row()).containsEntry("public_store_count", 1);
	}

	@Test
	void clickRequiresStoreId() throws Exception {
		for (String type : List.of("DIRECTIONS_CLICK", "ORDER_CLICK", "INSTAGRAM_CLICK")) {
			rejected(body("type", type));
		}
	}

	@Test
	void areaMenuViewRequiresAreaSlug() throws Exception {
		rejected(body("type", "AREA_MENU_VIEW"));
		rejected(body("type", "AREA_MENU_VIEW", "areaSlug", " "));
	}

	@Test
	void missingVisitorId() throws Exception {
		rejected(body("visitorId", null));
		rejected(body("visitorId", "not-a-uuid"));
	}

	@Test
	void missingTypeOrMenuSlug() throws Exception {
		rejected(body("type", null));
		rejected(body("menuSlug", null));
		rejected(body("menuSlug", ""));
	}

	@Test
	void oversizedSlugIsRejected() throws Exception {
		rejected(body("menuSlug", "a".repeat(101)));
		rejected(body("type", "AREA_MENU_VIEW", "areaSlug", "a".repeat(101)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "FAVORITE_ADD", "FAVORITE_REMOVE" })
	void favoriteAddStoredWithoutTarget(String type) throws Exception {
		accepted(event(body("type", type, "areaSlug", "sinjung", "storeId", seller())));

		assertThat(row()).containsEntry("event_type", type).containsEntry("menu_id", null)
				.containsEntry("area_id", null).containsEntry("store_id", null)
				.containsEntry("public_store_count", null);
	}

	@Test
	void favoriteRemoveWithoutMenuSlug() throws Exception {
		accepted(event(body("type", "FAVORITE_REMOVE", "menuSlug", null)));

		assertThat(row()).containsEntry("event_type", "FAVORITE_REMOVE").containsEntry("menu_id", null);
	}

	/** 방문자 번호와 정확한 시각이 남으면 직전의 메뉴 열람 행과 이어 저장한 메뉴를 알 수 있다. */
	@Test
	void favoriteEventIsNotLinkedToVisitorOrExactTime() throws Exception {
		clock.set(Instant.parse("2026-12-28T03:17:42.123Z"));

		accepted(event(body("type", "FAVORITE_ADD")));

		assertThat(row().get("visitor_id")).isNotNull().isNotEqualTo(visitor);
		assertThat(jdbc.queryForObject("select created_at = ?::timestamptz from usage_events", Boolean.class,
				"2026-12-28T03:00:00Z")).isTrue();
	}

	/** 저장된 행으로는 같은 방문자를 알 수 없으므로 중복을 거르지 않고 매번 센다. */
	@Test
	void everyFavoriteEventIsStoredWithItsOwnVisitorId() throws Exception {
		accepted(event(body("type", "FAVORITE_ADD")));
		accepted(event(body("type", "FAVORITE_ADD")));
		accepted(event(body("type", "FAVORITE_REMOVE")));
		accepted(event(body("type", "FAVORITE_REMOVE")));

		assertThat(jdbc.queryForObject("select count(distinct visitor_id) from usage_events", Integer.class))
				.isEqualTo(4);
	}

	@Test
	void favoriteEventsCountTowardHourlyCap() {
		UsageEventService capped = new UsageEventService(jdbc, clock, menus, areas, places, 2);
		UsageEventRequest favorite = new UsageEventRequest(visitor, UsageEventType.FAVORITE_ADD, null, null, null,
				null);

		for (int i = 0; i < 3; i++) {
			capped.record(favorite, false, BROWSER);
		}

		assertThat(count()).isEqualTo(2);
	}

	@Test
	void menuViewStillRequiresMenuSlug() throws Exception {
		rejected(body("menuSlug", null));
		rejected(body("menuSlug", " "));
	}

	@Test
	void databaseRequiresMenuForOtherTypes() {
		assertThatThrownBy(() -> jdbc.update(
				"insert into usage_events(visitor_id, event_type) values (?, 'MENU_VIEW')", visitor))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("usage_events_menu_required");
	}

	@Test
	void unknownType() throws Exception {
		rejected(body("type", "PURCHASE"));
	}

	@Test
	void noCsrfTokenNeeded() throws Exception {
		ResultActions result = mvc.perform(event(body()));

		result.andExpect(status().isNoContent());
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void otherPublicPostsStayClosed() throws Exception {
		mvc.perform(post("/api/public/menus").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isForbidden());
	}
}
