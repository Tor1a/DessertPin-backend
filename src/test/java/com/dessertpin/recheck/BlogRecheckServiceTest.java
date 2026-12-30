package com.dessertpin.recheck;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.discovery.BlogPost;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.RecordingPageRevalidator;
import com.dessertpin.support.StubBlogTitleSource;
import com.dessertpin.survey.StoreMenuService;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BlogRecheckServiceTest extends IntegrationTest {

	// 2026-12-30 10:00 KST
	private static final Instant NOW = Instant.parse("2026-12-30T01:00:00Z");
	private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
	// "르빵 중동점"은 본점 이름이 두 글자라 판정 대상이 아니므로(Task 3 규칙) 세 글자 이름을 쓴다.
	private static final String STORE = "르빵집 중동점";
	private static final String ADDRESS = "경기 부천시 원미구 길주로 105";
	private static final String QUERY = "르빵집 중동점 머랭롤";
	private static final String LINK = "https://blog.example/lebbang-1";

	@Autowired
	BlogRecheckService service;

	@Autowired
	StoreMenuService storeMenuService;

	@Autowired
	BlogRecheckRunRepository runs;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	StubBlogTitleSource source;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	MutableClock clock;

	private int areaId;
	private int menuId;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		source.reset();
		revalidator.reset();
		service.overrideDailyLimit(null);
		clock.set(NOW);
		areaId = PublicFixtures.area(jdbc, "bucheon-sinjungdong", "부천 신중동", 37.5, 126.7);
		menuId = PublicFixtures.menu(jdbc, "meringue-roll", "머랭롤", "TRENDING");
	}

	@AfterEach
	void 정리() {
		clock.reset();
		source.reset();
		service.overrideDailyLimit(null);
	}

	private UUID 매장(String name, boolean published) {
		UUID storeId = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published, first_published_at)
			values (?, ?, 37.5, 126.7, 'INDEPENDENT', 'ACTIVE', ?, now() - interval '365 days') returning id
			""", UUID.class, name, ADDRESS, published);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", storeId, areaId);
		return storeId;
	}

	private UUID 판매(UUID storeId, Instant lastVerifiedAt) {
		return jdbc.queryForObject("""
			insert into store_menus(store_id, menu_id, source_type, source_url, source_published_at,
			  first_seen_on, last_verified_at, published_at, first_published_at)
			values (?, ?, 'PUBLIC_POST', 'https://old.example/post', ?, ?, ?, ?, ?) returning id
			""", UUID.class, storeId, menuId, Timestamp.from(lastVerifiedAt), TODAY.minusDays(60),
				Timestamp.from(lastVerifiedAt), Timestamp.from(lastVerifiedAt), Timestamp.from(lastVerifiedAt));
	}

	private UUID 기본_판매() {
		return 판매(매장(STORE, true), NOW.minus(Duration.ofDays(40)));
	}

	private static BlogPost 맞는_글(String link, LocalDate date) {
		return new BlogPost(link, "르빵집 중동점 머랭롤 후기", date, "<b>부천</b> 신중동 빵집에 다녀왔어요");
	}

	private Map<String, Object> 행(UUID id) {
		return jdbc.queryForMap("select * from store_menus where id = ?", id);
	}

	private int 오늘_검색_합() {
		return jdbc.queryForObject("select coalesce(sum(searches), 0) from blog_recheck_runs", Integer.class);
	}

	@Test
	void 근거가_있으면_확인일과_근거를_바꾼다() {
		UUID id = 기본_판매();
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(2))));

		BlogRecheckRun run = service.runOnce();

		Map<String, Object> row = 행(id);
		assertThat(((Timestamp) row.get("last_verified_at")).toInstant()).isEqualTo(NOW);
		assertThat(row.get("source_url")).isEqualTo(LINK);
		assertThat(row.get("source_type")).isEqualTo("PUBLIC_POST");
		assertThat(((Timestamp) row.get("source_published_at")).toInstant())
			.isEqualTo(Instant.parse("2026-12-27T15:00:00Z"));
		assertThat(row.get("verified_by")).isEqualTo("AUTO");
		assertThat(((Timestamp) row.get("auto_checked_at")).toInstant()).isEqualTo(NOW);
		assertThat(run.verified()).isEqualTo(1);
		assertThat(run.attempted()).isEqualTo(1);
		assertThat(run.searches()).isEqualTo(1);
		assertThat(run.finishedAt()).isNotNull();
		assertThat(run.error()).isNull();
		assertThat(revalidator.calls()).as("확인일만 바뀌면 페이지를 갱신하지 않는다").isEmpty();
	}

	@Test
	void 두_번_못_찾으면_숨기고_페이지를_갱신한다() {
		UUID id = 기본_판매();

		BlogRecheckRun first = service.runOnce();
		assertThat(first.hidden()).isZero();
		assertThat(행(id).get("hidden_reason")).isNull();
		assertThat(revalidator.calls()).isEmpty();

		clock.advance(Duration.ofDays(8));
		BlogRecheckRun second = service.runOnce();

		Map<String, Object> row = 행(id);
		assertThat(row.get("hidden_reason")).isEqualTo("STALE");
		assertThat(row.get("auto_hidden_at")).isNotNull();
		assertThat(row.get("auto_miss_count")).isEqualTo(2);
		assertThat(second.hidden()).isEqualTo(1);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0))
			.contains("/", "/menus/meringue-roll", "/bucheon-sinjungdong/meringue-roll");
	}

	@Test
	void 숨긴_기록은_새_글이_나오면_다시_보인다() {
		UUID id = 기본_판매();
		jdbc.update("update store_menus set hidden_at = ?, hidden_reason = 'STALE', auto_hidden_at = ?, "
			+ "auto_miss_count = 2 where id = ?", Timestamp.from(NOW.minus(Duration.ofDays(5))),
				Timestamp.from(NOW.minus(Duration.ofDays(5))), id);
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(1))));

		BlogRecheckRun run = service.runOnce();

		Map<String, Object> row = 행(id);
		assertThat(row.get("hidden_reason")).isNull();
		assertThat(row.get("hidden_at")).isNull();
		assertThat(row.get("auto_hidden_at")).isNull();
		assertThat(row.get("auto_miss_count")).isEqualTo(0);
		assertThat(run.revived()).isEqualTo(1);
		assertThat(run.verified()).isEqualTo(1);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/", "/menus/meringue-roll");
	}

	@Test
	void 운영자_숨김은_대상이_아니다() {
		UUID id = 기본_판매();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", id);
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(1))));

		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isZero();
		assertThat(source.calls()).isZero();
		assertThat(행(id).get("hidden_reason")).isEqualTo("ADMIN");
		assertThat(행(id).get("auto_checked_at")).isNull();
	}

	@Test
	void 판매_종료는_되살리지_않는다() {
		UUID id = 기본_판매();
		jdbc.update("update store_menus set is_active = false where id = ?", id);
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(1))));

		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isZero();
		assertThat(행(id).get("is_active")).isEqualTo(false);
	}

	@Test
	void _7일_안에_확인된_기록은_건너뛴다() {
		UUID id = 판매(매장(STORE, true), NOW.minus(Duration.ofDays(6)));
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(1))));

		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isZero();
		assertThat(행(id).get("auto_checked_at")).isNull();
	}

	@Test
	void 비공개_매장도_확인일은_갱신하되_공개하지_않는다() {
		UUID storeId = 매장(STORE, false);
		UUID id = 판매(storeId, NOW.minus(Duration.ofDays(40)));
		source.willReturn(QUERY, 1, List.of(맞는_글(LINK, TODAY.minusDays(1))));

		BlogRecheckRun run = service.runOnce();

		assertThat(run.verified()).isEqualTo(1);
		assertThat(((Timestamp) 행(id).get("last_verified_at")).toInstant()).isEqualTo(NOW);
		assertThat(jdbc.queryForObject("select is_published from stores where id = ?", Boolean.class, storeId))
			.isFalse();
	}

	@Test
	void 짧은_가게_이름은_검색하지_않고_확인_시각만_남긴다() {
		UUID id = 판매(매장("르빵 중동점", true), NOW.minus(Duration.ofDays(40)));

		BlogRecheckRun run = service.runOnce();

		assertThat(source.calls()).isZero();
		assertThat(run.searches()).isZero();
		assertThat(run.attempted()).isZero();
		Map<String, Object> row = 행(id);
		assertThat(((Timestamp) row.get("auto_checked_at")).toInstant()).isEqualTo(NOW);
		assertThat(row.get("auto_miss_count")).isEqualTo(0);
		assertThat(row.get("verified_by")).isNull();
	}

	@Test
	void 하루_상한은_같은_날_실행들의_합이다() {
		service.overrideDailyLimit(2);
		판매(매장("르빵집 중동점", true), NOW.minus(Duration.ofDays(40)));
		판매(매장("르빵집 상동점", true), NOW.minus(Duration.ofDays(40)));
		판매(매장("르빵집 송내점", true), NOW.minus(Duration.ofDays(40)));

		BlogRecheckRun first = service.runOnce();
		assertThat(service.remainingToday()).isZero();
		clock.advance(Duration.ofHours(1));
		BlogRecheckRun second = service.runOnce();

		assertThat(first.searches()).isEqualTo(2);
		assertThat(second.searches()).isZero();
		assertThat(오늘_검색_합()).isEqualTo(2);
		assertThat(source.calls()).isEqualTo(2);

		// 다음 날(KST)에는 다시 쓸 수 있다.
		clock.set(Instant.parse("2026-12-30T15:30:00Z"));
		assertThat(service.remainingToday()).isEqualTo(2);
	}

	@Test
	void 일별_한도에_걸리면_멈춘다() {
		UUID id = 기본_판매();
		판매(매장("르빵집 상동점", true), NOW.minus(Duration.ofDays(40)));
		source.willFail(Reason.DAILY_QUOTA);

		BlogRecheckRun run = service.runOnce();

		assertThat(run.quotaHit()).isTrue();
		assertThat(run.searches()).isEqualTo(1);
		assertThat(run.finishedAt()).isNotNull();
		assertThat(행(id).get("auto_checked_at")).isNull();
		assertThat(jdbc.queryForObject("select count(*) from store_menus where auto_checked_at is not null",
			Integer.class)).isZero();
	}

	@Test
	void 연속_오류_10건이면_멈춘다() {
		for (int i = 0; i < 12; i++) {
			판매(매장("르빵집 " + i + "호점", true), NOW.minus(Duration.ofDays(40)));
		}
		source.willFail(Reason.FAILED);

		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isEqualTo(10);
		assertThat(run.error()).isEqualTo("TOO_MANY_ERRORS");
		assertThat(jdbc.queryForObject("select count(*) from store_menus where auto_checked_at is not null",
			Integer.class)).isZero();
	}

	@Test
	void 인증_실패면_이유를_남기고_멈춘다() {
		기본_판매();
		판매(매장("르빵집 상동점", true), NOW.minus(Duration.ofDays(40)));
		source.willFail(Reason.AUTH_FAILED);

		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isEqualTo(1);
		assertThat(run.error()).isEqualTo("AUTH_FAILED");
	}

	@Test
	void 키가_없으면_검색하지_않는다() {
		기본_판매();
		source.setAvailable(false);

		BlogRecheckRun run = service.runOnce();

		assertThat(run.error()).isEqualTo("NAVER_KEY_MISSING");
		assertThat(run.searches()).isZero();
		assertThat(run.finishedAt()).isNotNull();
	}

	@Test
	void 오래된_것부터_확인한다() {
		service.overrideDailyLimit(1);
		UUID checkedBefore = 판매(매장("르빵집 상동점", true), NOW.minus(Duration.ofDays(60)));
		jdbc.update("update store_menus set auto_checked_at = ? where id = ?",
			Timestamp.from(NOW.minus(Duration.ofDays(8))), checkedBefore);
		UUID neverChecked = 판매(매장(STORE, true), NOW.minus(Duration.ofDays(20)));

		service.runOnce();

		assertThat(((Timestamp) 행(neverChecked).get("auto_checked_at")).toInstant()).isEqualTo(NOW);
		assertThat(((Timestamp) 행(checkedBefore).get("auto_checked_at")).toInstant())
			.isEqualTo(NOW.minus(Duration.ofDays(8)));
	}

	@Test
	void 못_찾은_기록은_7일_안에_다시_검색하지_않는다() {
		UUID id = 기본_판매();
		service.runOnce();

		clock.advance(Duration.ofMinutes(5));
		BlogRecheckRun sameDay = service.runOnce();
		clock.advance(Duration.ofDays(1));
		BlogRecheckRun nextDay = service.runOnce();

		assertThat(sameDay.searches()).isZero();
		assertThat(nextDay.searches()).isZero();
		assertThat(행(id).get("auto_miss_count")).isEqualTo(1);
		assertThat(행(id).get("hidden_reason")).isNull();
	}

	@Test
	void 운영자가_다시_올리면_다음_한_번의_미발견으로_숨기지_않는다() {
		UUID id = 기본_판매();
		Timestamp eightDaysAgo = Timestamp.from(NOW.minus(Duration.ofDays(8)));
		jdbc.update("update store_menus set hidden_at = ?, hidden_reason = 'STALE', auto_hidden_at = ?, "
			+ "auto_checked_at = ?, auto_miss_count = 2 where id = ?", eightDaysAgo, eightDaysAgo, eightDaysAgo, id);

		storeMenuService.setHidden(id, false);
		assertThat(행(id).get("auto_miss_count")).isEqualTo(0);
		BlogRecheckRun run = service.runOnce();

		assertThat(run.searches()).isEqualTo(1);
		assertThat(run.hidden()).isZero();
		assertThat(행(id).get("hidden_reason")).isNull();
		assertThat(행(id).get("auto_miss_count")).isEqualTo(1);
	}

	@Test
	void 실행_중에도_검색_50건마다_진행_상황을_남긴다() {
		for (int i = 0; i < 52; i++) {
			판매(매장("르빵집 " + i + "호점", true), NOW.minus(Duration.ofDays(40)));
		}
		List<Integer> saved = new ArrayList<>();
		source.onFetch(() -> saved.add(오늘_검색_합()));

		service.runOnce();

		assertThat(saved).hasSize(52);
		assertThat(saved.get(49)).isZero();
		assertThat(saved.get(50)).isEqualTo(50);
		assertThat(jdbc.queryForObject("select attempted from blog_recheck_runs", Integer.class)).isEqualTo(52);
	}

	@Test
	void 마지막_실행을_돌려준다() {
		assertThat(runs.latest()).isEmpty();
		BlogRecheckRun run = service.runOnce();
		assertThat(runs.latest()).contains(run);
	}
}
