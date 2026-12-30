package com.dessertpin.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class HomeApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	int sinjung;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.reset();
		sinjung = area("sinjung", "신중동");
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private ResultActions home() throws Exception {
		return mvc.perform(get("/api/public/home")).andExpect(status().isOk());
	}

	private <T> T read(String path) throws Exception {
		return JsonPath.read(home().andReturn().getResponse().getContentAsString(), path);
	}

	private int area(String slug, String name) {
		return PublicFixtures.area(jdbc, slug, name, 37.5, 126.7);
	}

	private UUID store(String name, int... areaIds) {
		return PublicFixtures.publicStore(jdbc, name, 37.5, 126.7, areaIds);
	}

	private int menu(String slug, String name) {
		return PublicFixtures.menu(jdbc, slug, name, "TRENDING");
	}

	private void trendingSince(String slug, String name, String status, int daysAgo) {
		int id = PublicFixtures.menu(jdbc, slug, name, status);
		jdbc.update("update menus set trending_at = now() - make_interval(days => ?) where id = ?", daysAgo, id);
	}

	/** 뷰가 거르는 기준과 같은 DB 시각에서 거슬러 올라간 한국 날짜. */
	private String koreanDateOf(UUID storeMenuId) {
		return jdbc.queryForObject("""
				select (published_at at time zone 'Asia/Seoul')::date from store_menus where id = ?
				""", LocalDate.class, storeMenuId).toString();
	}

	private void seedTrendingMenus() {
		// 이름 순서는 유행 시작 순서와 반대다.
		IntStream.rangeClosed(1, 12)
				.forEach(d -> trendingSince("t" + d, "메뉴%02d".formatted(13 - d), "TRENDING", d));
		trendingSince("old", "메뉴99", "TRENDING", 40);
		trendingSince("steady", "스테디", "STEADY", 2);
		PublicFixtures.menu(jdbc, "candidate", "후보", "CANDIDATE");
	}

	@Test
	void 새로_뜨는_메뉴는_30일_안의_유행_메뉴를_최신순으로_10개까지_준다() throws Exception {
		seedTrendingMenus();

		List<String> slugs = read("$.newlyTrending[*].slug");

		assertThat(slugs).containsExactlyElementsOf(IntStream.rangeClosed(1, 10).mapToObj(d -> "t" + d).toList());
		home().andExpect(jsonPath("$.newlyTrending[0].name").value("메뉴12"))
				.andExpect(jsonPath("$.newlyTrending[0].trendingAt").isNotEmpty());
	}

	@Test
	void 유행한_지_30일이_지난_메뉴는_새로_뜨는_메뉴에서_빠지고_지켜보는_메뉴에는_남는다() throws Exception {
		trendingSince("recent", "최근", "TRENDING", 29);
		trendingSince("old", "지난", "TRENDING", 31);

		List<String> newlyTrending = read("$.newlyTrending[*].slug");
		List<String> tracking = read("$.tracking[*].slug");

		assertThat(newlyTrending).containsExactly("recent");
		assertThat(tracking).containsExactlyInAnyOrder("recent", "old");
	}

	@Test
	void 새로_발견_기준_시각은_앱_시계를_따른다() throws Exception {
		int m = menu("m", "머랭");
		PublicFixtures.sell(jdbc, store("가", sinjung), m, null, "1 day");
		home().andExpect(jsonPath("$.newlyTrending.length()").value(1))
				.andExpect(jsonPath("$.arrivals.length()").value(1));

		clock.advance(Duration.ofDays(31));

		home().andExpect(jsonPath("$.newlyTrending.length()").value(0))
				.andExpect(jsonPath("$.arrivals.length()").value(0))
				.andExpect(jsonPath("$.tracking.length()").value(1));
	}

	@Test
	void 지켜보는_메뉴는_유행_메뉴_전체를_이름순으로_준다() throws Exception {
		seedTrendingMenus();

		List<String> names = read("$.tracking[*].name");

		assertThat(names).hasSize(13).isSorted().doesNotContain("스테디", "후보");
		home().andExpect(jsonPath("$.tracking[0].slug").value("t12"));
	}

	@Test
	void 유행_디저트는_유행_메뉴만_판매_매장이_많은_순으로_주고_지역별로_판매_상권을_모두_붙인다() throws Exception {
		trendingSince("old", "오래된", "TRENDING", 20);
		trendingSince("new", "새것", "TRENDING", 1);
		trendingSince("newer", "더새것", "TRENDING", 0);
		trendingSince("steady", "스테디", "STEADY", 2);
		int m = jdbc.queryForObject("select id from menus where slug = 'old'", Integer.class);
		int hongdae = area("hongdae", "홍대");
		int gangnam = area("gangnam", "강남");
		int seongsu = area("seongsu", "성수");
		int pangyo = area("pangyo", "판교");
		for (String name : List.of("가", "나", "다")) {
			PublicFixtures.sell(jdbc, store(name, hongdae), m, null, "1 day");
		}
		for (String name : List.of("라", "마")) {
			PublicFixtures.sell(jdbc, store(name, gangnam), m, null, "1 day");
		}
		PublicFixtures.sell(jdbc, store("바", seongsu), m, null, "1 day");
		PublicFixtures.sell(jdbc, store("사", sinjung), m, null, "1 day");
		// 상권이 없는 매장은 지역의 매장 수와 그 외 매장 수에 센다.
		PublicFixtures.sell(jdbc, store("아"), m, null, "1 day");
		// 두 상권에 걸친 매장은 지역 매장 수에서 한 번만 센다.
		PublicFixtures.sell(jdbc, store("자", hongdae, gangnam), m, null, "1 day");
		UUID cha = store("차", pangyo);
		UUID ka = store("카");
		jdbc.update("update stores set address = '경기도 성남시 ' || name where id in (?, ?)", cha, ka);
		PublicFixtures.sell(jdbc, cha, m, null, "1 day");
		PublicFixtures.sell(jdbc, ka, m, null, "1 day");

		List<String> slugs = read("$.trending[*].slug");

		// 매장이 많은 순, 매장 수가 같으면 유행 시작 최신순이다.
		assertThat(slugs).containsExactly("old", "newer", "new");
		List<String> seoulAreas = read("$.trending[0].regions[0].areas[*].slug");
		// 상권은 매장 수가 많은 순, 같으면 이름순이다.
		assertThat(seoulAreas).containsExactly("hongdae", "gangnam", "seongsu", "sinjung");
		home().andExpect(jsonPath("$.trending[0].name").value("오래된"))
				.andExpect(jsonPath("$.trending[0].trendingAt").isNotEmpty())
				.andExpect(jsonPath("$.trending[0].storeCount").value(11))
				.andExpect(jsonPath("$.trending[0].regions.length()").value(2))
				.andExpect(jsonPath("$.trending[0].regions[0].name").value("서울"))
				.andExpect(jsonPath("$.trending[0].regions[0].storeCount").value(9))
				.andExpect(jsonPath("$.trending[0].regions[0].otherStoreCount").value(1))
				.andExpect(jsonPath("$.trending[0].regions[0].areas[0].name").value("홍대"))
				.andExpect(jsonPath("$.trending[0].regions[0].areas[0].storeCount").value(4))
				.andExpect(jsonPath("$.trending[0].regions[0].areas[1].storeCount").value(3))
				.andExpect(jsonPath("$.trending[0].regions[1].name").value("경기"))
				.andExpect(jsonPath("$.trending[0].regions[1].storeCount").value(2))
				.andExpect(jsonPath("$.trending[0].regions[1].otherStoreCount").value(1))
				.andExpect(jsonPath("$.trending[0].regions[1].areas[0].slug").value("pangyo"))
				.andExpect(jsonPath("$.trending[2].storeCount").value(0))
				.andExpect(jsonPath("$.trending[2].regions.length()").value(0));
	}

	@Test
	void 한글_이름은_가나다순이다() throws Exception {
		menu("ha", "하");
		menu("ganadara", "가나다라");

		List<String> names = read("$.tracking[*].name");

		assertThat(names).containsExactly("가나다라", "하");
	}

	@Test
	void 같은_날_들어온_메뉴는_매장_수를_한_줄로_센다() throws Exception {
		int m = menu("m", "머랭");
		UUID a = store("가", sinjung);
		UUID b = store("나", sinjung);
		UUID first = PublicFixtures.sell(jdbc, a, m, null, "1 day");
		PublicFixtures.sell(jdbc, a, m, "딸기", "1 day");
		PublicFixtures.sell(jdbc, b, m, null, "1 day");

		home().andExpect(jsonPath("$.arrivals.length()").value(1))
				.andExpect(jsonPath("$.arrivals[0].areaSlug").value("sinjung"))
				.andExpect(jsonPath("$.arrivals[0].areaName").value("신중동"))
				.andExpect(jsonPath("$.arrivals[0].entries.length()").value(1))
				.andExpect(jsonPath("$.arrivals[0].entries[0].date").value(koreanDateOf(first)))
				.andExpect(jsonPath("$.arrivals[0].entries[0].menuSlug").value("m"))
				.andExpect(jsonPath("$.arrivals[0].entries[0].menuName").value("머랭"))
				.andExpect(jsonPath("$.arrivals[0].entries[0].storeCount").value(2));
	}

	@Test
	void 매장의_같은_메뉴는_가장_이른_공개일로_한_번만_센다() throws Exception {
		int m = menu("m", "머랭");
		UUID c = store("다", sinjung);
		UUID earliest = PublicFixtures.sell(jdbc, c, m, null, "3 days");
		PublicFixtures.sell(jdbc, c, m, "딸기", "1 day");

		home().andExpect(jsonPath("$.arrivals[0].entries.length()").value(1))
				.andExpect(jsonPath("$.arrivals[0].entries[0].date").value(koreanDateOf(earliest)))
				.andExpect(jsonPath("$.arrivals[0].entries[0].storeCount").value(1));
	}

	@Test
	void 처음_공개한_지_30일이_지난_판매처는_빠진다() throws Exception {
		int m = menu("m", "머랭");
		PublicFixtures.sell(jdbc, store("가", sinjung), m, null, "31 days");
		UUID again = store("나", sinjung);
		PublicFixtures.sell(jdbc, again, m, null, "31 days");
		PublicFixtures.sell(jdbc, again, m, "딸기", "1 day");

		home().andExpect(jsonPath("$.arrivals.length()").value(0));
	}

	/** 시계를 고정하고 그 시각을 돌려준다. DB 시계와 조금 어긋나도 뷰에 나오도록 "오늘"은 1시간 전으로 둔다. */
	private Instant fixClock() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.set(now);
		return now;
	}

	private static Instant daysBefore(Instant now, int days) {
		return days == 0 ? now.minus(Duration.ofHours(1)) : now.minus(Duration.ofDays(days));
	}

	private static String koreanDate(Instant instant) {
		return LocalDate.ofInstant(instant, ZoneId.of("Asia/Seoul")).toString();
	}

	private UUID line(UUID storeId, int menuId, String displayName, Instant firstPublishedAt, Instant publishedAt) {
		UUID id = PublicFixtures.sell(jdbc, storeId, menuId, displayName, "0 days");
		jdbc.update("update store_menus set first_published_at = ?, published_at = ? where id = ?",
				utc(firstPublishedAt), utc(publishedAt), id);
		return id;
	}

	private void storeFirstPublished(UUID storeId, Instant at) {
		jdbc.update("update stores set first_published_at = ? where id = ?", utc(at), storeId);
	}

	private void menuFirstPublished(int menuId, Instant at) {
		jdbc.update("update menus set first_published_at = ? where id = ?", utc(at), menuId);
	}

	private static OffsetDateTime utc(Instant instant) {
		return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
	}

	private void assertNoArrivals() throws Exception {
		home().andExpect(jsonPath("$.arrivals.length()").value(0));
	}

	private void assertSingleArrival(Instant at) throws Exception {
		home().andExpect(jsonPath("$.arrivals.length()").value(1))
				.andExpect(jsonPath("$.arrivals[0].entries.length()").value(1))
				.andExpect(jsonPath("$.arrivals[0].entries[0].date").value(koreanDate(at)))
				.andExpect(jsonPath("$.arrivals[0].entries[0].storeCount").value(1));
	}

	@Test
	void 숨겼다가_해제한_판매처는_신규로_치지_않는다() throws Exception {
		Instant now = fixClock();
		UUID id = line(store("가", sinjung), menu("m", "머랭"), null, daysBefore(now, 40), daysBefore(now, 40));
		jdbc.update("update store_menus set hidden_at = ?, hidden_reason = 'ADMIN' where id = ?",
				utc(daysBefore(now, 3)), id);
		jdbc.update("update store_menus set hidden_at = null, hidden_reason = null where id = ?", id);

		assertNoArrivals();
	}

	@Test
	void 판매를_재개해도_첫_등재가_30일_전이면_신규가_아니다() throws Exception {
		Instant now = fixClock();
		line(store("가", sinjung), menu("m", "머랭"), null, daysBefore(now, 40), daysBefore(now, 0));

		assertNoArrivals();
	}

	@Test
	void 판매를_재개한_판매처는_첫_등재일로_나온다() throws Exception {
		Instant now = fixClock();
		line(store("가", sinjung), menu("m", "머랭"), null, daysBefore(now, 5), daysBefore(now, 0));

		assertSingleArrival(daysBefore(now, 5));
	}

	@Test
	void 숨긴_줄도_매장과_메뉴의_최초_등재에_들어간다() throws Exception {
		Instant now = fixClock();
		UUID store = store("가", sinjung);
		int m = menu("m", "머랭");
		UUID old = line(store, m, null, daysBefore(now, 40), daysBefore(now, 40));
		jdbc.update("update store_menus set hidden_at = ?, hidden_reason = 'ADMIN' where id = ?",
				utc(daysBefore(now, 1)), old);
		line(store, m, "딸기", daysBefore(now, 0), daysBefore(now, 0));

		assertNoArrivals();
	}

	@Test
	void 매장을_다시_공개해도_신규가_아니다() throws Exception {
		Instant now = fixClock();
		UUID store = store("가", sinjung);
		storeFirstPublished(store, daysBefore(now, 100));
		line(store, menu("m", "머랭"), null, daysBefore(now, 50), daysBefore(now, 50));
		jdbc.update("update stores set is_published = false where id = ?", store);
		jdbc.update("update stores set is_published = true where id = ?", store);

		assertNoArrivals();
	}

	@Test
	void 늦게_공개한_매장의_판매처는_매장_최초_공개일로_나온다() throws Exception {
		Instant now = fixClock();
		UUID store = store("가", sinjung);
		storeFirstPublished(store, daysBefore(now, 2));
		line(store, menu("m", "머랭"), null, daysBefore(now, 10), daysBefore(now, 10));

		assertSingleArrival(daysBefore(now, 2));
	}

	@Test
	void 후보_시절에_조사한_판매처는_메뉴를_처음_공개한_날로_나온다() throws Exception {
		Instant now = fixClock();
		int m = menu("m", "머랭");
		menuFirstPublished(m, daysBefore(now, 1));
		line(store("가", sinjung), m, null, daysBefore(now, 40), daysBefore(now, 40));

		assertSingleArrival(daysBefore(now, 1));
	}

	@Test
	void 메뉴가_다시_유행해도_신규가_아니다() throws Exception {
		Instant now = fixClock();
		int m = menu("m", "머랭");
		menuFirstPublished(m, daysBefore(now, 100));
		jdbc.update("update menus set trending_at = ? where id = ?", utc(daysBefore(now, 0)), m);
		line(store("가", sinjung), m, null, daysBefore(now, 50), daysBefore(now, 50));

		assertNoArrivals();
	}

	@Test
	void 최초_등재_시각이_빈_판매처는_등재_시각으로_나온다() throws Exception {
		Instant now = fixClock();
		line(store("가", sinjung), menu("m", "머랭"), null, null, daysBefore(now, 3));

		assertSingleArrival(daysBefore(now, 3));
	}

	@Test
	void 비공개_매장과_숨긴_판매처는_빠진다() throws Exception {
		int m = menu("m", "머랭");
		UUID closed = store("비공개", sinjung);
		PublicFixtures.sell(jdbc, closed, m, null, "1 day");
		jdbc.update("update stores set is_published = false where id = ?", closed);
		UUID hidden = PublicFixtures.sell(jdbc, store("숨김", sinjung), m, null, "1 day");
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", hidden);

		home().andExpect(jsonPath("$.arrivals.length()").value(0));
	}

	@Test
	void 날짜는_한국_날짜다() throws Exception {
		clock.set(Instant.parse("2026-12-21T03:00:00Z"));
		int m = menu("m", "머랭");
		UUID store = store("가", sinjung);
		Instant published = Instant.parse("2026-12-19T16:30:00Z");
		// 픽스처의 매장·메뉴 최초 공개는 실제 시각 기준이라, 판매 줄보다 이른 고정 시각으로 둔다.
		storeFirstPublished(store, published.minus(Duration.ofDays(1)));
		menuFirstPublished(m, published.minus(Duration.ofDays(1)));
		line(store, m, null, published, published);
		assertThat(koreanDate(published)).isEqualTo("2026-12-20");

		home().andExpect(jsonPath("$.arrivals[0].entries[0].date").value("2026-12-20"));
	}

	@Test
	void 상권은_이름순이고_상권_안은_최신_날짜_다음_메뉴_이름순이며_20줄까지다() throws Exception {
		int sangdong = area("sangdong", "상동");
		UUID both = store("가", sinjung, sangdong);
		IntStream.range(0, 24).forEach(i -> PublicFixtures.sell(jdbc, both,
				menu("m%02d".formatted(i), "메뉴%02d".formatted(i)), null, "3 days"));
		PublicFixtures.sell(jdbc, both, menu("new", "힣새메뉴"), null, "1 day");
		area("empty", "가나동");

		List<String> areas = read("$.arrivals[*].areaSlug");
		assertThat(areas).containsExactly("sangdong", "sinjung");
		for (int i = 0; i < 2; i++) {
			List<String> menus = read("$.arrivals[" + i + "].entries[*].menuSlug");
			assertThat(menus).hasSize(20).startsWith("new", "m00", "m01").endsWith("m18");
		}
	}

	@Test
	void 상권이_없는_매장은_어느_상권에도_나오지_않는다() throws Exception {
		int m = menu("m", "머랭");
		PublicFixtures.sell(jdbc, store("외딴집"), m, null, "1 day");

		home().andExpect(jsonPath("$.arrivals.length()").value(0));
	}

	@Test
	void 데이터가_없으면_세_영역_모두_빈_배열이다() throws Exception {
		home().andExpect(jsonPath("$.newlyTrending.length()").value(0))
				.andExpect(jsonPath("$.arrivals.length()").value(0))
				.andExpect(jsonPath("$.tracking.length()").value(0));
	}
}
