package com.dessertpin.place;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class PublicUpdatesApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	Instant now;
	int sinjung;
	int sangdong;
	int meringue;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		// 뷰는 DB 시각을 보므로 앱 시계는 실제 시각에 고정한다.
		now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.set(now);
		sinjung = area("sinjung", "신중동");
		sangdong = area("sangdong", "상동");
		meringue = menu("meringue", "머랭", "TRENDING");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private int area(String slug, String name) {
		return PublicFixtures.area(jdbc, slug, name, 37.5, 126.7);
	}

	private int menu(String slug, String name, String status) {
		return PublicFixtures.menu(jdbc, slug, name, status);
	}

	private UUID store(String name, int... areaIds) {
		return PublicFixtures.publicStore(jdbc, name, 37.5, 126.7, areaIds);
	}

	private Instant ago(int days) {
		return now.minus(Duration.ofDays(days));
	}

	/** 처음과 마지막 공개 시각을 정해 판매 줄을 넣는다. */
	private UUID line(UUID storeId, int menuId, Instant firstPublishedAt, Instant publishedAt) {
		UUID id = PublicFixtures.sell(jdbc, storeId, menuId, null, "0 days");
		jdbc.update("update store_menus set first_published_at = ?, published_at = ? where id = ?",
				firstPublishedAt.atOffset(ZoneOffset.UTC), publishedAt.atOffset(ZoneOffset.UTC), id);
		return id;
	}

	private UUID line(UUID storeId, int menuId, int daysAgo) {
		return line(storeId, menuId, ago(daysAgo), ago(daysAgo));
	}

	private ResultActions updates(String areas, String menus, String since) throws Exception {
		var request = get("/api/public/updates");
		if (areas != null) {
			request.param("areas", areas);
		}
		if (menus != null) {
			request.param("menus", menus);
		}
		if (since != null) {
			request.param("since", since);
		}
		return mvc.perform(request);
	}

	private ResultActions ok(String areas, String menus, Instant since) throws Exception {
		return updates(areas, menus, since == null ? null : since.toString()).andExpect(status().isOk());
	}

	private void badRequest(String areas, String menus, String since) throws Exception {
		updates(areas, menus, since).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	private static String slugs(int count) {
		return IntStream.range(0, count).mapToObj(i -> "s" + i).collect(Collectors.joining(","));
	}

	@Test
	void returnsOnlyPublicAreasAndMenus() throws Exception {
		menu("candidate", "후보", "CANDIDATE");
		menu("archived", "지난메뉴", "ARCHIVED");

		ok("sinjung, gone ,sangdong,sinjung,", "archived,candidate,nothing,meringue,meringue", null)
				.andExpect(jsonPath("$.areas[*].slug", contains("sinjung", "sangdong")))
				.andExpect(jsonPath("$.areas[*].name", contains("신중동", "상동")))
				.andExpect(jsonPath("$.menus[*].slug", contains("archived", "meringue")))
				.andExpect(jsonPath("$.menus[*].name", contains("지난메뉴", "머랭")));
	}

	@Test
	void itemsAfterSinceGroupedByAreaMenu() throws Exception {
		int bagel = menu("bagel", "베이글", "STEADY");
		UUID both = store("가", sinjung, sangdong);
		line(both, meringue, 2);
		line(store("나", sinjung), meringue, 1);
		line(store("다", sinjung), meringue, 20);
		line(store("라", sinjung), bagel, 1);

		ok("sinjung,sangdong", "meringue", ago(10))
				.andExpect(jsonPath("$.since").value(ago(10).toString()))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].areaSlug").value("sinjung"))
				.andExpect(jsonPath("$.items[0].areaName").value("신중동"))
				.andExpect(jsonPath("$.items[0].menuSlug").value("meringue"))
				.andExpect(jsonPath("$.items[0].menuName").value("머랭"))
				.andExpect(jsonPath("$.items[0].storeCount").value(2))
				.andExpect(jsonPath("$.items[0].latestAt").value(ago(1).toString()))
				.andExpect(jsonPath("$.items[1].areaSlug").value("sangdong"))
				.andExpect(jsonPath("$.items[1].storeCount").value(1))
				.andExpect(jsonPath("$.items[1].latestAt").value(ago(2).toString()))
				// 두 상권에 속한 매장은 한 번만 센다.
				.andExpect(jsonPath("$.total").value(2));
	}

	@Test
	void noMenusMeansAllMenusInAreas() throws Exception {
		line(store("가", sinjung), meringue, 2);
		line(store("나", sinjung), menu("bagel", "베이글", "STEADY"), 1);
		line(store("다", sangdong), meringue, 1);

		ok("sinjung", null, ago(10))
				.andExpect(jsonPath("$.menus", empty()))
				.andExpect(jsonPath("$.items[*].menuSlug", contains("bagel", "meringue")))
				.andExpect(jsonPath("$.total").value(2));
	}

	@Test
	void requestedMenusNoneOfWhichArePublicGiveNoItems() throws Exception {
		line(store("가", sinjung), meringue, 1);

		ok("sinjung", "gone", ago(10))
				.andExpect(jsonPath("$.items", empty()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void noSinceReturnsNoItems() throws Exception {
		line(store("가", sinjung), meringue, 1);

		ok("sinjung", "meringue", null)
				.andExpect(jsonPath("$.since").value(nullValue()))
				.andExpect(jsonPath("$.areas.length()").value(1))
				.andExpect(jsonPath("$.menus.length()").value(1))
				.andExpect(jsonPath("$.items", empty()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void resumedSaleNotCounted() throws Exception {
		line(store("가", sinjung), meringue, ago(40), ago(1));

		ok("sinjung", null, ago(10))
				.andExpect(jsonPath("$.items", empty()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void onlyCurrentlyPublic() throws Exception {
		UUID closed = store("비공개", sinjung);
		line(closed, meringue, 1);
		jdbc.update("update stores set is_published = false where id = ?", closed);
		UUID hidden = line(store("숨김", sinjung), meringue, 1);
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", hidden);
		line(store("지난", sinjung), menu("archived", "지난메뉴", "ARCHIVED"), 1);

		ok("sinjung", null, ago(10))
				.andExpect(jsonPath("$.items", empty()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void itemsLatestFirstMax20AndTotalCountsAll() throws Exception {
		UUID store = store("가", sinjung);
		IntStream.range(0, 25)
				.forEach(i -> line(store, menu("m%02d".formatted(i), "메뉴%02d".formatted(i), "TRENDING"), 25 - i));

		ok("sinjung", null, ago(30))
				.andExpect(jsonPath("$.items.length()").value(20))
				.andExpect(jsonPath("$.items[0].menuSlug").value("m24"))
				.andExpect(jsonPath("$.items[19].menuSlug").value("m05"))
				.andExpect(jsonPath("$.total").value(25));
	}

	@Test
	void tooManyAreas400() throws Exception {
		badRequest(slugs(6), null, null);
	}

	@Test
	void noAreas400() throws Exception {
		badRequest(null, "meringue", null);
		badRequest(" , ", null, null);
	}

	@Test
	void tooManyMenus400() throws Exception {
		badRequest("sinjung", slugs(21), null);
	}

	@Test
	void tooLongSlug400() throws Exception {
		badRequest("a".repeat(101), null, null);
		badRequest("sinjung", "a".repeat(101), null);
	}

	@Test
	void badSince400() throws Exception {
		badRequest("sinjung", null, "yesterday");
		badRequest("sinjung", null, "2026-12-26");
	}

	@Test
	void oldSinceClampedTo90Days() throws Exception {
		line(store("가", sinjung), meringue, 100);
		jdbc.update("update stores set first_published_at = now() - interval '200 days'");
		jdbc.update("update menus set first_published_at = now() - interval '200 days'");

		ok("sinjung", null, ago(300))
				.andExpect(jsonPath("$.since").value(ago(90).toString()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void futureSinceClampedToNow() throws Exception {
		updates("sinjung", null, "+999999999-01-01T00:00:00Z").andExpect(status().isOk())
				.andExpect(jsonPath("$.since").value(now.toString()))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void noStoreHeader() throws Exception {
		ok("sinjung", null, null).andExpect(header().string("Cache-Control", "no-store"));
	}
}
