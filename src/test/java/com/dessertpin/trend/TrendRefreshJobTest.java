package com.dessertpin.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.dessertpin.menu.MenuRepository;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.StubSearchTrendSource;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class TrendRefreshJobTest extends IntegrationTest {

	static final LocalDate YESTERDAY = LocalDate.of(2026, 12, 20);

	@Autowired
	TrendRefreshJob job;

	@Autowired
	TrendService service;

	@Autowired
	MenuRepository menus;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	StubSearchTrendSource stub;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		stub.reset();
		clock.set(Instant.parse("2026-12-21T00:00:00Z"));
	}

	@AfterEach
	void 되돌린다() {
		clock.reset();
		stub.reset();
	}

	int menu(String slug, String status) {
		return jdbc.queryForObject("insert into menus(slug, name, status) values (?, ?, ?) returning id",
				Integer.class, slug, slug + "-이름", status);
	}

	int snapshotCount(int menuId) {
		return jdbc.queryForObject("select count(*) from menu_trend_snapshots where menu_id = ?", Integer.class,
				menuId);
	}

	static List<DailyRatio> surge() {
		List<DailyRatio> list = new ArrayList<>();
		LocalDate start = YESTERDAY.minusDays(55);
		for (int i = 0; i < 56; i++) {
			list.add(new DailyRatio(start.plusDays(i), i < 49 ? 10 : 40));
		}
		return list;
	}

	@Test
	void 후보와_유행_중_메뉴만_조회한다() {
		menu("a", "CANDIDATE");
		menu("b", "TRENDING");
		menu("c", "FADING");
		menu("d", "ARCHIVED");

		TrendRunSummary summary = job.runOnce();

		assertThat(stub.calls()).hasSize(2);
		assertThat(summary.targets()).isEqualTo(2);
		assertThat(summary.refreshed()).isEqualTo(2);
		assertThat(summary.skipped()).isFalse();
	}

	@Test
	void 한_메뉴가_실패해도_나머지는_조회한다() {
		int first = menu("a", "CANDIDATE");
		int second = menu("b", "CANDIDATE");
		stub.failFor("a-이름", Reason.FAILED);

		TrendRunSummary summary = job.runOnce();

		assertThat(summary.failed()).isEqualTo(1);
		assertThat(summary.refreshed()).isEqualTo(1);
		assertThat(summary.stoppedByRateLimit()).isFalse();
		assertThat(snapshotCount(first)).isZero();
		assertThat(snapshotCount(second)).isEqualTo(1);
	}

	@Test
	void 한도_초과면_그날_실행을_멈춘다() {
		menu("a", "CANDIDATE");
		menu("b", "CANDIDATE");
		stub.failFor("a-이름", Reason.RATE_LIMITED);

		TrendRunSummary summary = job.runOnce();

		assertThat(stub.calls()).hasSize(1);
		assertThat(summary.stoppedByRateLimit()).isTrue();
		assertThat(summary.refreshed()).isZero();
	}

	@Test
	void 일별_한도_초과도_그날_실행을_멈춘다() {
		menu("a", "CANDIDATE");
		menu("b", "CANDIDATE");
		stub.failFor("a-이름", Reason.DAILY_QUOTA);

		TrendRunSummary summary = job.runOnce();

		assertThat(stub.calls()).hasSize(1);
		assertThat(summary.stoppedByRateLimit()).isTrue();
	}

	@Test
	void 키가_틀리면_그날_실행을_멈춘다() {
		menu("a", "CANDIDATE");
		menu("b", "CANDIDATE");
		stub.failFor("a-이름", Reason.AUTH_FAILED);

		TrendRunSummary summary = job.runOnce();

		assertThat(stub.calls()).hasSize(1);
		assertThat(summary.stoppedByAuthFailure()).isTrue();
		assertThat(summary.stoppedByRateLimit()).isFalse();
		assertThat(summary.refreshed()).isZero();
		assertThat(summary.failed()).isEqualTo(1);
	}

	@Test
	void 키가_없으면_건너뛴다() {
		menu("a", "CANDIDATE");
		stub.setAvailable(false);

		TrendRunSummary summary = job.runOnce();

		assertThat(stub.calls()).isEmpty();
		assertThat(summary.skipped()).isTrue();
		assertThat(summary.refreshed()).isZero();
	}

	@Test
	void 급상승한_메뉴_수를_센다() {
		menu("a", "CANDIDATE");
		menu("b", "TRENDING");
		stub.willReturn(surge());

		TrendRunSummary summary = job.runOnce();

		assertThat(summary.signalsRecorded()).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from menu_signals", Integer.class)).isEqualTo(2);

		TrendRunSummary again = job.runOnce();
		assertThat(again.refreshed()).isEqualTo(2);
		assertThat(again.signalsRecorded()).isZero();
	}

	@Test
	void 대상이_없으면_아무것도_하지_않는다() {
		menu("c", "FADING");

		TrendRunSummary summary = job.runOnce();

		assertThat(summary).isEqualTo(new TrendRunSummary(0, 0, 0, 0, false, false, false));
		assertThat(stub.calls()).isEmpty();
	}

	@Test
	void 조회_사이에_삭제된_메뉴는_실패로_세고_계속한다() {
		int first = menu("a", "CANDIDATE");
		int second = menu("b", "CANDIDATE");
		// 첫 조회가 일어나는 순간 둘째 메뉴를 지운다.
		stub.onFetch(() -> jdbc.update("delete from menus where id = ?", second));

		TrendRunSummary summary = job.runOnce();

		assertThat(summary.targets()).isEqualTo(2);
		assertThat(summary.refreshed()).isEqualTo(1);
		assertThat(summary.failed()).isEqualTo(1);
		assertThat(snapshotCount(first)).isEqualTo(1);
	}

	@Test
	void 예약이_켜져_있으면_scheduled가_한_번_실행한다() {
		menu("a", "CANDIDATE");
		TrendRefreshJob enabled = new TrendRefreshJob(service, stub, menus, new TrendScheduleProperties(true, 0));

		enabled.scheduled();

		assertThat(stub.calls()).hasSize(1);
	}

	@Test
	void 예약_실행_중_예외는_scheduled_밖으로_나가지_않는다() {
		SearchTrendSource broken = new SearchTrendSource() {
			@Override
			public String key() {
				return "naver-datalab";
			}

			@Override
			public boolean available() {
				throw new IllegalStateException("예기치 못한 오류(테스트)");
			}

			@Override
			public List<DailyRatio> fetch(List<String> keywords, LocalDate start, LocalDate end) {
				throw new IllegalStateException("호출되면 안 됨");
			}
		};
		TrendRefreshJob enabled = new TrendRefreshJob(service, broken, menus, new TrendScheduleProperties(true, 0));

		assertThatCode(enabled::scheduled).doesNotThrowAnyException();
	}

	@Test
	void 예약_작업은_테스트에서_꺼져_있다() {
		menu("a", "CANDIDATE");
		job.scheduled();
		assertThat(stub.calls()).isEmpty();
	}
}
