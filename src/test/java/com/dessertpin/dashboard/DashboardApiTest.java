package com.dessertpin.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.Signals;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class DashboardApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");
	private static final LocalDate TODAY = LocalDate.ofInstant(NOW, ZoneId.of("Asia/Seoul"));

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	AdminLogin admin;

	@BeforeEach
	void setUp() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private UUID store(String name, String type, Instant lastCheckedAt) {
		return jdbc.queryForObject("""
				insert into stores(name, address, lat, lng, store_type, status, is_published, last_checked_at)
				values (?, '서울', 37.5, 126.8, ?, 'ACTIVE', true, ?) returning id
				""", UUID.class, name, type, lastCheckedAt == null ? null : Timestamp.from(lastCheckedAt));
	}

	private ResultActions dashboard() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/dashboard"))).andExpect(status().isOk());
	}

	private <T> T read(String url, String path) throws Exception {
		String json = mvc.perform(admin.auth(get(url))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(json, path);
	}

	private UUID frequent(String name, Instant lastCheckedAt) {
		UUID id = store(name, "INDEPENDENT", lastCheckedAt);
		jdbc.update("update stores set check_tier = 'FREQUENT' where id = ?", id);
		return id;
	}

	@Test
	void 조사_칸은_조사_화면의_할_일과_같은_수() throws Exception {
		store("C", "INDEPENDENT", NOW.minus(Duration.ofDays(1)));
		// 미조사·기한 지난 WEEKLY 매장은 수에만 들고 할 일은 아니다.
		store("미조사", "INDEPENDENT", null);
		store("기한지남", "INDEPENDENT", NOW.minus(Duration.ofDays(8)));
		UUID b = frequent("B", NOW.minus(Duration.ofDays(8)));
		UUID a = frequent("A", null);
		store("편의점", "CONVENIENCE", null);

		dashboard()
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.survey.todo").value(2))
				.andExpect(jsonPath("$.survey.unchecked").value(2))
				.andExpect(jsonPath("$.survey.overdue").value(2))
				.andExpect(jsonPath("$.survey.top[*].name", contains("A", "B")))
				.andExpect(jsonPath("$.survey.top[0].storeId").value(a.toString()))
				.andExpect(jsonPath("$.survey.top[0].lastCheckedAt").value(nullValue()))
				.andExpect(jsonPath("$.survey.top[0].dueAt").value(nullValue()))
				.andExpect(jsonPath("$.survey.top[1].storeId").value(b.toString()))
				.andExpect(jsonPath("$.survey.top[1].lastCheckedAt").value("2026-12-20T03:00:00Z"));

		Map<String, Integer> counts = read("/api/admin/survey", "$.counts");
		assertThat(counts).containsEntry("todo", 2).containsEntry("unchecked", 2).containsEntry("overdue", 2);
		List<String> todoIds = read("/api/admin/survey?due=true", "$.stores[*].id");
		assertThat(todoIds).containsExactly(a.toString(), b.toString());
		String dueAt = read("/api/admin/dashboard", "$.survey.top[1].dueAt");
		List<String> surveyDueAt = read("/api/admin/survey", "$.stores[?(@.id == '" + b + "')].dueAt");
		assertThat(surveyDueAt).containsExactly(dueAt);
	}

	@Test
	void 할_일은_재확인_먼저_그다음_기한이_이른_순() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		// 등록 순서를 기한 순서와 반대로 둔다.
		frequent("나중", NOW.minus(Duration.ofDays(20)));
		frequent("먼저", NOW.minus(Duration.ofDays(40)));
		recheck(store("제보", "INDEPENDENT", NOW.minus(Duration.ofDays(1))), menu, "ENDED", 1);

		dashboard().andExpect(jsonPath("$.survey.top[*].name", contains("제보", "먼저", "나중")));
	}

	@Test
	void top은_5곳까지() throws Exception {
		for (int i = 0; i < 7; i++) {
			frequent("가게" + i, null);
		}

		dashboard()
				.andExpect(jsonPath("$.survey.todo").value(7))
				.andExpect(jsonPath("$.survey.unchecked").value(7))
				.andExpect(jsonPath("$.survey.top.length()").value(5));
	}

	@Test
	void 블로그_재확인_기록이_없으면_null() throws Exception {
		dashboard().andExpect(jsonPath("$.blogRecheck").value(nullValue()));
	}

	@Test
	void 블로그_재확인은_마지막_실행과_하루_상한() throws Exception {
		jdbc.update("insert into blog_recheck_runs(started_at, finished_at, searches) values (?, ?, 3)",
				Timestamp.from(NOW.minus(Duration.ofDays(2))), Timestamp.from(NOW.minus(Duration.ofDays(2))));
		jdbc.update("""
				insert into blog_recheck_runs(started_at, finished_at, attempted, verified, hidden, revived, searches,
				  quota_hit)
				values (?, ?, 12, 7, 2, 1, 12, true)
				""", Timestamp.from(NOW.minus(Duration.ofHours(1))), Timestamp.from(NOW.minus(Duration.ofMinutes(50))));

		dashboard()
				.andExpect(jsonPath("$.blogRecheck.startedAt").value("2026-12-28T02:00:00Z"))
				.andExpect(jsonPath("$.blogRecheck.verified").value(7))
				.andExpect(jsonPath("$.blogRecheck.hidden").value(2))
				.andExpect(jsonPath("$.blogRecheck.revived").value(1))
				.andExpect(jsonPath("$.blogRecheck.searches").value(12))
				.andExpect(jsonPath("$.blogRecheck.dailyLimit").value(500))
				.andExpect(jsonPath("$.blogRecheck.quotaHit").value(true))
				.andExpect(jsonPath("$.blogRecheck.running").value(false));
	}

	@Test
	void 승격_가능한_후보만() throws Exception {
		clock.reset(); // 신호의 observed_at은 DB의 now()라 실제 시각으로 판정한다.
		int second = PublicFixtures.menu(jdbc, "x-b", "후보나", "CANDIDATE");
		int first = PublicFixtures.menu(jdbc, "x-a", "후보가", "CANDIDATE");
		int single = PublicFixtures.menu(jdbc, "y", "후보다", "CANDIDATE");
		int trending = PublicFixtures.menu(jdbc, "t", "유행", "TRENDING");
		Signals.qualify(jdbc, second);
		Signals.qualify(jdbc, first);
		Signals.qualify(jdbc, trending);
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())",
				single);

		dashboard()
				.andExpect(jsonPath("$.promotable[*].id", contains(first, second)))
				.andExpect(jsonPath("$.promotable[*].name", contains("후보가", "후보나")));
	}

	@Test
	void 승격_임박은_한_종_인정에_공급이나_관찰이_하나_있는_후보() throws Exception {
		int supply = candidate("supply", "공급임박");
		signal(supply, "EXTERNAL_DEMAND", null, 1);
		signal(supply, "SUPPLY", "cafe.a", 1);
		int observed = candidate("observed", "관찰임박");
		signal(observed, "SUPPLY", "cafe.a", 1);
		signal(observed, "SUPPLY", "cafe.b", 1);
		signal(observed, "OBSERVATION", "me", 2);

		int promotable = candidate("done", "승격가능");
		signal(promotable, "EXTERNAL_DEMAND", null, 1);
		signal(promotable, "INTERNAL_DEMAND", null, 1);
		signal(promotable, "SUPPLY", "cafe.a", 1);
		int noQualified = candidate("none", "인정없음");
		signal(noQualified, "SUPPLY", "cafe.a", 1);
		int noPartial = candidate("demand", "수요만");
		signal(noPartial, "EXTERNAL_DEMAND", null, 1);
		int expiredPartial = candidate("expired", "만료");
		signal(expiredPartial, "EXTERNAL_DEMAND", null, 1);
		signal(expiredPartial, "SUPPLY", "cafe.a", 16);
		int trending = PublicFixtures.menu(jdbc, "t", "유행", "TRENDING");
		signal(trending, "EXTERNAL_DEMAND", null, 1);
		signal(trending, "SUPPLY", "cafe.a", 1);

		dashboard()
				.andExpect(jsonPath("$.nearPromotion[*].id", contains(observed, supply)))
				.andExpect(jsonPath("$.nearPromotion[1].name").value("공급임박"))
				// 외부 수요(7일)가 공급(15일)보다 먼저 만료된다.
				.andExpect(jsonPath("$.nearPromotion[1].earliestExpiry").value("2027-01-03T03:00:00Z"))
				.andExpect(jsonPath("$.nearPromotion[1].progress.typesNeeded").value(1))
				.andExpect(jsonPath("$.nearPromotion[1].progress.types[0].counted").value(1))
				.andExpect(jsonPath("$.nearPromotion[1].progress.types.length()").value(4));
	}

	@Test
	void 승격_임박은_만료가_이른_순_5개까지() throws Exception {
		// 등록 순서를 만료 순서와 반대로 둔다.
		for (int daysAgo = 1; daysAgo <= 6; daysAgo++) {
			int menu = candidate("m" + daysAgo, "후보" + daysAgo);
			signal(menu, "EXTERNAL_DEMAND", null, daysAgo);
			signal(menu, "SUPPLY", "cafe.a", 1);
		}

		dashboard().andExpect(jsonPath("$.nearPromotion[*].name", contains("후보6", "후보5", "후보4", "후보3", "후보2")));
	}

	@Test
	void 새_후보_수는_새_후보_목록과_같다() throws Exception {
		discovery("두바이쫀득쿠키", 9);
		discovery("머랭쿠키", 8);
		discovery("드문단어", 1);

		List<Object> items = read("/api/admin/discoveries", "$.items");
		assertThat(items).hasSize(2);
		dashboard().andExpect(jsonPath("$.discoveries.pending").value(items.size()));
	}

	@Test
	void 검색어_수는_검색어_목록과_같다() throws Exception {
		PublicFixtures.menu(jdbc, "dubai", "두바이쫀득쿠키", "CANDIDATE");
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) "
				+ "select '두바이쫀득쿠키', id, 'ALIAS' from menus where slug = 'dubai'");
		searched("두바이쫀득");
		searched("없는메뉴");
		searched("없는간식");

		List<Object> all = read("/api/admin/searches/unmatched", "$");
		List<Object> withCandidates = read("/api/admin/searches/unmatched", "$[?(@.candidates.length() > 0)]");
		assertThat(all).hasSize(3);
		assertThat(withCandidates).hasSize(1);
		dashboard()
				.andExpect(jsonPath("$.searches.unmatched").value(all.size()))
				.andExpect(jsonPath("$.searches.withCandidates").value(withCandidates.size()));
	}

	@Test
	void noStoreViewsTopFiveByVisitors() throws Exception {
		int gangnam = PublicFixtures.area(jdbc, "gangnam", "강남", 37.5, 127.0);
		int mapo = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int ga = PublicFixtures.menu(jdbc, "ga", "가과자", "TRENDING");
		int na = PublicFixtures.menu(jdbc, "na", "나과자", "ARCHIVED");
		int da = PublicFixtures.menu(jdbc, "da", "다과자", "STEADY");
		int candidate = PublicFixtures.menu(jdbc, "hubo", "후보", "CANDIDATE");
		Instant recent = NOW.minus(Duration.ofDays(1));
		UUID repeat = UUID.randomUUID();
		// 방문자 3명, 3회
		for (int i = 0; i < 3; i++) {
			areaView(UUID.randomUUID(), mapo, da, 0, recent);
		}
		// 방문자 2명, 4회: 조회 수는 순서에 영향이 없다
		areaView(repeat, mapo, na, 0, recent);
		areaView(repeat, mapo, na, 0, recent);
		areaView(repeat, mapo, na, 0, recent);
		areaView(UUID.randomUUID(), mapo, na, 0, recent);
		// 방문자 2명, 2회: 상권 이름 순, 그다음 메뉴 이름 순
		for (int[] pair : new int[][] { { mapo, ga }, { gangnam, da }, { gangnam, ga } }) {
			areaView(UUID.randomUUID(), pair[0], pair[1], 0, recent);
			areaView(UUID.randomUUID(), pair[0], pair[1], 0, recent);
		}
		// 방문자 1명: 6번째라 빠진다
		areaView(UUID.randomUUID(), gangnam, na, 0, recent);
		for (int i = 0; i < 4; i++) {
			areaView(UUID.randomUUID(), gangnam, candidate, 0, recent);
		}

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.top[*].areaSlug",
						contains("mapo", "gangnam", "gangnam", "mapo", "mapo")))
				.andExpect(jsonPath("$.noStoreViews.top[*].menuSlug", contains("da", "ga", "da", "ga", "na")))
				.andExpect(jsonPath("$.noStoreViews.top[*].visitors", contains(3, 2, 2, 2, 2)))
				.andExpect(jsonPath("$.noStoreViews.top[*].views", contains(3, 2, 2, 2, 4)))
				.andExpect(jsonPath("$.noStoreViews.top[*].requesters", contains(0, 0, 0, 0, 0)))
				.andExpect(jsonPath("$.noStoreViews.top[0].areaName").value("마포"))
				.andExpect(jsonPath("$.noStoreViews.top[0].menuName").value("다과자"));
	}

	@Test
	void noStoreRowsMergeViewsAndRequests() throws Exception {
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int menu = PublicFixtures.menu(jdbc, "ga", "가과자", "TRENDING");
		UUID repeat = UUID.randomUUID();
		areaView(repeat, area, menu, 0, NOW.minus(Duration.ofDays(1)));
		areaView(repeat, area, menu, 0, NOW.minus(Duration.ofDays(1)));
		areaRequest(repeat, area, menu, NOW.minus(Duration.ofDays(1)));
		areaRequest(repeat, area, menu, NOW.minus(Duration.ofDays(2)));
		areaRequest(UUID.randomUUID(), area, menu, NOW.minus(Duration.ofDays(30)).plusSeconds(1));
		areaRequest(UUID.randomUUID(), area, menu, NOW.minus(Duration.ofDays(30)).minusSeconds(1));

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.top.length()").value(1))
				.andExpect(jsonPath("$.noStoreViews.top[0].requesters").value(2))
				.andExpect(jsonPath("$.noStoreViews.top[0].views").value(2))
				.andExpect(jsonPath("$.noStoreViews.top[0].visitors").value(1));
	}

	@Test
	void requestsOnlyRowWhenNoViews() throws Exception {
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int asked = PublicFixtures.menu(jdbc, "asked", "요청", "TRENDING");
		// 요청을 받은 뒤 보관한 메뉴는 뺀다.
		int archived = PublicFixtures.menu(jdbc, "archived", "보관", "ARCHIVED");
		int old = PublicFixtures.menu(jdbc, "old", "오래", "TRENDING");
		int candidate = PublicFixtures.menu(jdbc, "hubo", "후보", "CANDIDATE");
		int sold = PublicFixtures.menu(jdbc, "sold", "판매", "TRENDING");
		Instant recent = NOW.minus(Duration.ofDays(20));
		areaRequest(UUID.randomUUID(), area, asked, recent);
		areaRequest(UUID.randomUUID(), area, old, NOW.minus(Duration.ofDays(31)));
		areaRequest(UUID.randomUUID(), area, candidate, recent);
		areaRequest(UUID.randomUUID(), area, archived, recent);
		// 요청한 뒤 판매처가 생긴 곳은 뺀다.
		areaRequest(UUID.randomUUID(), area, sold, recent);
		PublicFixtures.sell(jdbc, PublicFixtures.publicStore(jdbc, "가게", 37.5, 126.9, area), sold, null, "1 day");

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.top[*].menuSlug", contains("asked")))
				.andExpect(jsonPath("$.noStoreViews.top[0].areaSlug").value("mapo"))
				.andExpect(jsonPath("$.noStoreViews.top[0].areaName").value("마포"))
				.andExpect(jsonPath("$.noStoreViews.top[0].menuName").value("요청"))
				.andExpect(jsonPath("$.noStoreViews.top[0].requesters").value(1))
				.andExpect(jsonPath("$.noStoreViews.top[0].views").value(0))
				.andExpect(jsonPath("$.noStoreViews.top[0].visitors").value(0))
				.andExpect(jsonPath("$.noStoreViews.recordingSince").value(nullValue()));
	}

	@Test
	void viewRowStaysWithoutRequestersWhenRequestsExcluded() throws Exception {
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int sold = PublicFixtures.menu(jdbc, "sold", "가판매", "TRENDING");
		int archived = PublicFixtures.menu(jdbc, "archived", "나보관", "ARCHIVED");
		Instant recent = NOW.minus(Duration.ofDays(1));
		for (int menu : new int[] { sold, archived }) {
			areaView(UUID.randomUUID(), area, menu, 0, recent);
			areaRequest(UUID.randomUUID(), area, menu, recent);
		}
		PublicFixtures.sell(jdbc, PublicFixtures.publicStore(jdbc, "가게", 37.5, 126.9, area), sold, null, "1 day");

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.top[*].menuSlug", contains("sold", "archived")))
				.andExpect(jsonPath("$.noStoreViews.top[*].requesters", contains(0, 0)))
				.andExpect(jsonPath("$.noStoreViews.top[*].views", contains(1, 1)));
	}

	@Test
	void orderedByRequestersThenVisitors() throws Exception {
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int viewed = PublicFixtures.menu(jdbc, "viewed", "가조회", "TRENDING");
		int one = PublicFixtures.menu(jdbc, "one", "나요청", "TRENDING");
		int both = PublicFixtures.menu(jdbc, "both", "다둘다", "TRENDING");
		int two = PublicFixtures.menu(jdbc, "two", "라요청", "TRENDING");
		Instant recent = NOW.minus(Duration.ofDays(1));
		for (int i = 0; i < 3; i++) {
			areaView(UUID.randomUUID(), area, viewed, 0, recent);
		}
		areaRequest(UUID.randomUUID(), area, one, recent);
		areaRequest(UUID.randomUUID(), area, both, recent);
		areaView(UUID.randomUUID(), area, both, 0, recent);
		areaRequest(UUID.randomUUID(), area, two, recent);
		areaRequest(UUID.randomUUID(), area, two, recent);

		dashboard().andExpect(jsonPath("$.noStoreViews.top[*].menuSlug", contains("two", "both", "one", "viewed")));
	}

	@Test
	void excludesOlderThan7DaysAndNonZeroCounts() throws Exception {
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		int old = PublicFixtures.menu(jdbc, "old", "오래", "TRENDING");
		int sold = PublicFixtures.menu(jdbc, "sold", "판매", "TRENDING");
		int inside = PublicFixtures.menu(jdbc, "inside", "최근", "TRENDING");
		Instant oldest = NOW.minus(Duration.ofDays(30));
		areaView(UUID.randomUUID(), area, old, 0, oldest);
		areaView(UUID.randomUUID(), area, old, 0, NOW.minus(Duration.ofDays(7)).minusSeconds(1));
		areaView(UUID.randomUUID(), area, sold, 1, NOW.minus(Duration.ofHours(1)));
		areaView(UUID.randomUUID(), area, inside, 0, NOW.minus(Duration.ofDays(7)).plusSeconds(1));
		jdbc.update("insert into usage_events(visitor_id, event_type, menu_id, created_at) values (?, 'MENU_VIEW', ?, ?)",
				UUID.randomUUID(), inside, NOW.atOffset(ZoneOffset.UTC));

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.top[*].menuSlug", contains("inside")))
				.andExpect(jsonPath("$.noStoreViews.top[0].views").value(1))
				.andExpect(jsonPath("$.noStoreViews.recordingSince").value(oldest.toString()));
	}

	@Test
	void favoriteEventsDoNotStartViewRecording() throws Exception {
		jdbc.update("insert into usage_events(visitor_id, event_type, created_at) values (?, 'FAVORITE_ADD', ?)",
				UUID.randomUUID(), NOW.minus(Duration.ofDays(1)).atOffset(ZoneOffset.UTC));

		dashboard()
				.andExpect(jsonPath("$.noStoreViews.recordingSince").value(nullValue()))
				.andExpect(jsonPath("$.noStoreViews.top.length()").value(0));
	}

	@Test
	void recordingSinceNullWhenNoEvents() throws Exception {
		dashboard()
				.andExpect(jsonPath("$.noStoreViews.recordingSince").value(nullValue()))
				.andExpect(jsonPath("$.noStoreViews.top.length()").value(0));
	}

	@Test
	void listsRisingMenuWithNoSurveyedStore() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "up", "급상승", "CANDIDATE");
		snapshot(menu, "NAVER", true, 2.4, 2);
		store("가게", "INDEPENDENT", null);

		dashboard()
				.andExpect(jsonPath("$.risingUnsurveyed[*].id", contains(menu)))
				.andExpect(jsonPath("$.risingUnsurveyed[0].name").value("급상승"))
				.andExpect(jsonPath("$.risingUnsurveyed[0].riseRatio").value(2.4))
				.andExpect(jsonPath("$.risingUnsurveyed[0].fetchedAt").value("2026-12-26T03:00:00Z"));
	}

	@Test
	void excludesWhenAnyIndependentStoreSurveyed() throws Exception {
		UUID surveyed = store("조사함", "INDEPENDENT", null);
		store("안함", "INDEPENDENT", null);
		for (String result : List.of("FOUND", "NOT_FOUND", "ENDED")) {
			int menu = PublicFixtures.menu(jdbc, result, result, "TRENDING");
			snapshot(menu, "NAVER", true, 2.0, 1);
			check(surveyed, menu, "INCONCLUSIVE");
			check(surveyed, menu, result);
		}
		// 개인 매장도 체인 지점도 아닌 곳의 기록은 조사로 치지 않는다.
		int convenienceOnly = PublicFixtures.menu(jdbc, "convenience-only", "편의점만", "TRENDING");
		snapshot(convenienceOnly, "NAVER", true, 2.0, 1);
		check(store("편의점", "CONVENIENCE", null), convenienceOnly, "FOUND");

		dashboard().andExpect(jsonPath("$.risingUnsurveyed[*].id", contains(convenienceOnly)));
	}

	@Test
	void inconclusiveDoesNotCountAsSurveyed() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "up", "급상승", "TRENDING");
		snapshot(menu, "NAVER", true, 2.0, 1);
		check(store("가게", "INDEPENDENT", null), menu, "INCONCLUSIVE");

		dashboard().andExpect(jsonPath("$.risingUnsurveyed[*].id", contains(menu)));
	}

	@Test
	void checkAtInactiveStoreDoesNotCountAsSurveyed() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "up", "급상승", "TRENDING");
		snapshot(menu, "NAVER", true, 2.0, 1);
		for (String inactive : List.of("CLOSED", "TEMP_CLOSED")) {
			UUID closed = store(inactive, "INDEPENDENT", null);
			jdbc.update("update stores set status = ? where id = ?", inactive, closed);
			check(closed, menu, "FOUND");
		}

		dashboard().andExpect(jsonPath("$.risingUnsurveyed[*].id", contains(menu)));
	}

	@Test
	void excludesStaleOrNotRising() throws Exception {
		int stale = PublicFixtures.menu(jdbc, "stale", "오래됨", "TRENDING");
		snapshot(stale, "NAVER", true, 2.0, 8);
		int cooled = PublicFixtures.menu(jdbc, "cooled", "식음", "TRENDING");
		snapshot(cooled, "OLD", true, 3.0, 2);
		snapshot(cooled, "NAVER", false, 1.0, 1);
		int archived = PublicFixtures.menu(jdbc, "archived", "보관", "ARCHIVED");
		snapshot(archived, "NAVER", true, 2.0, 1);
		int boundary = PublicFixtures.menu(jdbc, "boundary", "경계", "TRENDING");
		snapshot(boundary, "NAVER", true, 2.0, 7);

		dashboard().andExpect(jsonPath("$.risingUnsurveyed[*].id", contains(boundary)));
	}

	@Test
	void ordersByRiseRatioDescNullsLastMax5() throws Exception {
		Double[] ratios = { null, 1.5, 3.0, 2.0, 5.0, 4.0 };
		for (int i = 0; i < ratios.length; i++) {
			snapshot(PublicFixtures.menu(jdbc, "m" + i, "메뉴" + i, "TRENDING"), "NAVER", true, ratios[i], 1);
		}

		dashboard().andExpect(jsonPath("$.risingUnsurveyed[*].name",
				contains("메뉴4", "메뉴5", "메뉴2", "메뉴3", "메뉴1")));

		jdbc.update("delete from menu_trend_snapshots where rise_ratio > 1.5");

		dashboard()
				.andExpect(jsonPath("$.risingUnsurveyed[*].name", contains("메뉴1", "메뉴0")))
				.andExpect(jsonPath("$.risingUnsurveyed[1].riseRatio").value(nullValue()));
	}

	@Test
	void risingUnsurveyedEmptyArrayWhenNone() throws Exception {
		dashboard().andExpect(jsonPath("$.risingUnsurveyed.length()").value(0));
	}

	@Test
	void dashboardRechecksTop5Oldest() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		int archived = PublicFixtures.menu(jdbc, "old", "보관", "ARCHIVED");
		// 등록 순서를 요청 순서와 반대로 둔다.
		for (int hours = 1; hours <= 7; hours++) {
			recheck(store("가게" + hours, "INDEPENDENT", null), menu, "ENDED", hours);
		}
		// 조사할 수 없는 매장과 보관한 메뉴는 조사 화면에 없으므로 세지 않는다.
		UUID closed = store("폐업", "INDEPENDENT", null);
		jdbc.update("update stores set status = 'CLOSED' where id = ?", closed);
		recheck(closed, menu, "ENDED", 100);
		recheck(store("편의점", "CONVENIENCE", null), menu, "ENDED", 100);
		recheck(store("보관메뉴", "INDEPENDENT", null), archived, "ENDED", 100);

		dashboard()
				.andExpect(jsonPath("$.rechecks.count").value(7))
				.andExpect(jsonPath("$.rechecks.top[*].storeName", contains("가게7", "가게6", "가게5", "가게4", "가게3")))
				.andExpect(jsonPath("$.rechecks.top[0].storeId").isString())
				.andExpect(jsonPath("$.rechecks.top[0].menuName").value("머랭"))
				.andExpect(jsonPath("$.rechecks.top[0].kind").value("ENDED"))
				.andExpect(jsonPath("$.rechecks.top[0].requestedAt").value("2026-12-27T20:00:00Z"));
	}

	@Test
	void dashboardPendingGroupCount() throws Exception {
		int menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		int area = PublicFixtures.area(jdbc, "mapo", "마포", 37.5, 126.9);
		UUID store = store("가게", "INDEPENDENT", null);
		report("ENDED", menu, store, null, null, "PENDING");
		report("ENDED", menu, store, null, null, "PENDING");
		report("NEW_STORE", menu, null, "새 가게", area, "PENDING");
		report("NEW_STORE", menu, null, "새가게", area, "PENDING");
		report("NEW_STORE", menu, null, "다른 가게", area, "PENDING");
		report("NEW_STORE", menu, null, "처리됨", area, "REJECTED");

		dashboard().andExpect(jsonPath("$.reports.pending").value(3));
	}

	@Test
	void rechecksAndReportsEmptyWhenNone() throws Exception {
		dashboard()
				.andExpect(jsonPath("$.rechecks.count").value(0))
				.andExpect(jsonPath("$.rechecks.top.length()").value(0))
				.andExpect(jsonPath("$.reports.pending").value(0));
	}

	@Test
	void 로그인_없이_401() throws Exception {
		mvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());
	}

	private void recheck(UUID storeId, int menuId, String kind, int hoursAgo) {
		jdbc.update("insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, ?, ?)",
				storeId, menuId, NOW.minus(Duration.ofHours(hoursAgo)).atOffset(ZoneOffset.UTC), kind);
	}

	private void report(String kind, int menuId, UUID storeId, String storeName, Integer areaId, String status) {
		jdbc.update("insert into reports(kind, menu_id, store_id, store_name, area_id, visitor_id, status) "
				+ "values (?, ?, ?, ?, ?, ?, ?)", kind, menuId, storeId, storeName, areaId, UUID.randomUUID(), status);
	}

	private int candidate(String slug, String name) {
		return PublicFixtures.menu(jdbc, slug, name, "CANDIDATE");
	}

	private void signal(int menuId, String type, String sourceKey, int daysAgo) {
		jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, observed_at) values (?, ?, ?, ?)",
				menuId, type, sourceKey, NOW.minus(Duration.ofDays(daysAgo)).atOffset(ZoneOffset.UTC));
	}

	private void snapshot(int menuId, String source, boolean rising, Double riseRatio, int daysAgo) {
		jdbc.update("insert into menu_trend_snapshots(menu_id, source, fetched_at, recent_avg, baseline_avg, "
				+ "rise_ratio, is_rising, weekly_averages, keywords) values (?, ?, ?, 1, 1, ?, ?, '{}', '{}')",
				menuId, source, NOW.minus(Duration.ofDays(daysAgo)).atOffset(ZoneOffset.UTC), riseRatio, rising);
	}

	private void check(UUID storeId, int menuId, String result) {
		jdbc.update("insert into menu_checks(check_session_id, store_id, menu_id, result) values (?, ?, ?, ?)",
				UUID.randomUUID(), storeId, menuId, result);
	}

	private void areaView(UUID visitorId, int areaId, int menuId, int storeCount, Instant at) {
		jdbc.update("insert into usage_events(visitor_id, event_type, menu_id, area_id, public_store_count, created_at) "
				+ "values (?, 'AREA_MENU_VIEW', ?, ?, ?, ?)", visitorId, menuId, areaId, storeCount,
				at.atOffset(ZoneOffset.UTC));
	}

	private void areaRequest(UUID visitorId, int areaId, int menuId, Instant at) {
		jdbc.update("insert into area_requests(area_id, menu_id, visitor_id, created_at) values (?, ?, ?, ?)",
				areaId, menuId, visitorId, at.atOffset(ZoneOffset.UTC));
	}

	private void discovery(String term, int recentPosts) {
		long id = jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, classification, decision) "
				+ "values (?, ?, 'MENU', 'PENDING') returning id", Long.class, term, TODAY.minusDays(3));
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values (?, ?, ?)", id, TODAY,
				recentPosts);
	}

	private void searched(String query) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) values (?, 0, ?)", query,
				NOW.minus(Duration.ofHours(1)).atOffset(ZoneOffset.UTC));
	}
}
