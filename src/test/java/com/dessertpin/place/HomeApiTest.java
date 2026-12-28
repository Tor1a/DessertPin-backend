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
import java.time.ZoneId;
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
		UUID id = PublicFixtures.sell(jdbc, store("가", sinjung), m, null, "1 day");
		jdbc.update("update store_menus set published_at = '2026-12-19T16:30:00Z' where id = ?", id);
		assertThat(LocalDate.ofInstant(Instant.parse("2026-12-19T16:30:00Z"), ZoneId.of("Asia/Seoul")))
				.hasToString("2026-12-20");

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
