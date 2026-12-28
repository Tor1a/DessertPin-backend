package com.dessertpin.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuTerm;
import com.dessertpin.menu.MenuTermRepository;
import com.dessertpin.menu.TermRelation;
import com.dessertpin.signal.MenuSignalService;
import com.dessertpin.signal.SignalStanding;
import com.dessertpin.signal.dto.SignalResponse;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.StubSearchTrendSource;
import com.dessertpin.trend.TrendSourceException.Reason;
import com.dessertpin.trend.dto.TrendResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class TrendServiceTest extends IntegrationTest {

	static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z"); // 2026-12-21T09:00+09:00

	@Autowired
	TrendService service;

	@Autowired
	MenuService menuService;

	@Autowired
	MenuTermRepository terms;

	@Autowired
	MenuSignalService signalService;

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
		clock.set(NOW);
	}

	@AfterEach
	void 되돌린다() {
		clock.reset();
		stub.reset();
	}

	Integer menu(String name, String slug) {
		return menuService.create(name, slug).getId();
	}

	/** end까지 56일: 앞 49일은 before, 마지막 7일은 recent. */
	static List<DailyRatio> series(LocalDate end, double before, double recent) {
		List<DailyRatio> list = new ArrayList<>();
		LocalDate start = end.minusDays(55);
		for (int i = 0; i < 56; i++) {
			list.add(new DailyRatio(start.plusDays(i), i < 49 ? before : recent));
		}
		return list;
	}

	static final LocalDate YESTERDAY = LocalDate.of(2026, 12, 20);

	int signalCount(int menuId) {
		return jdbc.queryForObject("select count(*) from menu_signals where menu_id = ?", Integer.class, menuId);
	}

	int snapshotCount(int menuId) {
		return jdbc.queryForObject("select count(*) from menu_trend_snapshots where menu_id = ?", Integer.class,
				menuId);
	}

	@Test
	void 어제까지_57일을_조회한다() {
		int id = menu("두쫀쿠", "dujjonku");
		service.refresh(id);
		assertThat(stub.calls()).hasSize(1);
		assertThat(stub.calls().get(0).start()).isEqualTo(LocalDate.of(2026, 10, 25));
		assertThat(stub.calls().get(0).end()).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(stub.calls().get(0).keywords()).containsExactly("두쫀쿠");
	}

	@Test
	void 검색어는_이름과_별칭이고_관련_브랜드는_빼며_5개까지() {
		List<MenuTerm> list = new ArrayList<>();
		list.add(MenuTerm.of(1, "두쫀쿠", TermRelation.ALIAS)); // 이름과 정규화가 같은 표기(백필분)
		for (int i = 1; i <= 6; i++) {
			list.add(MenuTerm.of(1, "별칭" + i, TermRelation.ALIAS));
		}
		list.add(MenuTerm.of(1, "브랜드", TermRelation.RELATED_BRAND));
		assertThat(TrendService.keywordsFor("두쫀 쿠", list)).containsExactly("두쫀 쿠", "별칭1", "별칭2", "별칭3",
				"별칭4");
		assertThat(TrendService.keywordsFor("A", List.of(MenuTerm.of(1, "브랜드", TermRelation.RELATED_BRAND))))
				.containsExactly("A");
	}

	@Test
	void 급상승이면_외부_수요_신호를_기록한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));

		TrendResponse response = service.refresh(id);

		assertThat(response.rising()).isTrue();
		assertThat(response.signalRecorded()).isTrue();
		assertThat(response.riseRatio()).isEqualTo(4.0);
		Map<String, Object> signal = jdbc.queryForMap(
				"select signal_type, source_key, evidence_url, observed_at::text as observed_at, note "
						+ "from menu_signals where menu_id = ?", id);
		assertThat(signalCount(id)).isEqualTo(1);
		assertThat(signal.get("signal_type")).isEqualTo("EXTERNAL_DEMAND");
		assertThat(signal.get("source_key")).isEqualTo("naver-datalab");
		assertThat(signal.get("evidence_url")).isEqualTo("https://datalab.naver.com/keyword/trendSearch.naver");
		assertThat(jdbc.queryForObject("select observed_at from menu_signals where menu_id = ?",
				java.sql.Timestamp.class, id).toInstant()).isEqualTo(Instant.parse("2026-12-19T15:00:00Z"));
		assertThat(signal.get("note")).isEqualTo(
				"네이버 검색어 트렌드 2026-12-14~2026-12-20: 최근 1주 평균 40.0, 직전 4주 평균 10.0 (4.0배)");
		assertThat(jdbc.queryForObject("select first_signal_at is not null from menus where id = ?", Boolean.class,
				id)).isTrue();
	}

	@Test
	void 앞_4주_검색이_없으면_메모에_검색_없음이라고_적는다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 0, 12.3));
		TrendResponse response = service.refresh(id);
		assertThat(response.riseRatio()).isNull();
		assertThat(response.signalRecorded()).isTrue();
		assertThat(jdbc.queryForObject("select note from menu_signals where menu_id = ?", String.class, id))
				.isEqualTo("네이버 검색어 트렌드 2026-12-14~2026-12-20: 최근 1주 평균 12.3, 직전 4주 평균 0.0 (직전 4주 검색 없음)");
	}

	@Test
	void 급상승이_아니면_신호를_기록하지_않고_결과만_저장한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 15));

		TrendResponse response = service.refresh(id);

		assertThat(response.rising()).isFalse();
		assertThat(response.signalRecorded()).isFalse();
		assertThat(signalCount(id)).isZero();
		assertThat(snapshotCount(id)).isEqualTo(1);
		assertThat(service.latest(id)).isPresent();
		assertThat(service.latest(id).get().weeklyAverages()).hasSize(8);
	}

	@Test
	void 응답에_빠진_날이_있어도_오류없이_0으로_계산한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(List.of(new DailyRatio(YESTERDAY, 70)));
		TrendResponse response = service.refresh(id);
		assertThat(response.recentAvg()).isEqualTo(10.0);
		assertThat(response.baselineAvg()).isZero();
		assertThat(response.riseRatio()).isNull();
		assertThat(response.signalRecorded()).isTrue();
	}

	@Test
	void 지금까지_조회한_적이_없으면_latest는_비어_있다() {
		int id = menu("두쫀쿠", "dujjonku");
		assertThat(service.latest(id)).isEmpty();
	}

	@Test
	void 처음에_검색_없던_메뉴가_나중에_급상승하면_결과를_덮어쓴다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(List.of());
		service.refresh(id);
		assertThat(service.latest(id).get().rising()).isFalse();
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);
		assertThat(snapshotCount(id)).isEqualTo(1);
		assertThat(service.latest(id).get().rising()).isTrue();
	}

	@Test
	void 이미_기록했으면_28일_안에는_다시_기록하지_않는다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);

		clock.advance(Duration.ofDays(1));
		Instant second = Instant.parse("2026-12-22T00:00:00Z");
		stub.willReturn(series(YESTERDAY.plusDays(1), 10, 40));
		TrendResponse response = service.refresh(id);

		assertThat(response.rising()).isTrue();
		assertThat(response.signalRecorded()).isFalse();
		assertThat(signalCount(id)).isEqualTo(1);
		assertThat(snapshotCount(id)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select fetched_at from menu_trend_snapshots where menu_id = ?",
				java.sql.Timestamp.class, id).toInstant()).isEqualTo(second);
	}

	@Test
	void 급상승이_이어지고_매일_조회해도_신호는_28일째에_두_번째가_생긴다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);
		for (int day = 1; day <= 27; day++) {
			clock.advance(Duration.ofDays(1));
			stub.willReturn(series(YESTERDAY.plusDays(day), 10, 40));
			assertThat(service.refresh(id).signalRecorded()).as("day %d", day).isFalse();
			assertThat(signalCount(id)).as("day %d", day).isEqualTo(1);
		}
		clock.advance(Duration.ofDays(1));
		stub.willReturn(series(YESTERDAY.plusDays(28), 10, 40));
		assertThat(service.refresh(id).signalRecorded()).isTrue();
		assertThat(signalCount(id)).isEqualTo(2);
	}

	long onlySignalId(int menuId) {
		return jdbc.queryForObject("select id from menu_signals where menu_id = ?", Long.class, menuId);
	}

	@Test
	void 운영자가_자동_신호를_지워도_28일_안에는_다시_기록하지_않는다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);
		signalService.remove(id, onlySignalId(id));
		assertThat(signalCount(id)).isZero();

		clock.advance(Duration.ofDays(1));
		stub.willReturn(series(YESTERDAY.plusDays(1), 10, 40));
		TrendResponse response = service.refresh(id);

		assertThat(response.rising()).isTrue();
		assertThat(response.signalRecorded()).isFalse();
		assertThat(signalCount(id)).isZero();
	}

	@Test
	void 운영자가_지운_뒤_28일이_지나면_다시_기록한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);
		signalService.remove(id, onlySignalId(id));

		for (int day = 1; day <= 27; day++) { // 매일 조회해도 마지막 기록 시각은 지워지지 않는다
			clock.advance(Duration.ofDays(1));
			stub.willReturn(series(YESTERDAY.plusDays(day), 10, 40));
			assertThat(service.refresh(id).signalRecorded()).as("day %d", day).isFalse();
		}
		clock.advance(Duration.ofDays(1));
		stub.willReturn(series(YESTERDAY.plusDays(28), 10, 40));
		assertThat(service.refresh(id).signalRecorded()).isTrue();
		assertThat(signalCount(id)).isEqualTo(1);
	}

	@Test
	void 마지막_하루가_아직_없으면_하루_앞당긴_창으로_판정한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY.minusDays(1), 10, 22)); // 어제 값 없음

		TrendResponse response = service.refresh(id);

		assertThat(response.endDate()).isEqualTo(YESTERDAY.minusDays(1));
		assertThat(response.startDate()).isEqualTo(YESTERDAY.minusDays(56));
		assertThat(response.rising()).isTrue();
		assertThat(response.riseRatio()).isGreaterThanOrEqualTo(2.0);
		assertThat(jdbc.queryForObject("select observed_at from menu_signals where menu_id = ?",
				java.sql.Timestamp.class, id).toInstant()).isEqualTo(Instant.parse("2026-12-18T15:00:00Z"));
	}

	@Test
	void 마지막_이틀이_없으면_앞당기지_않고_0으로_계산한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY.minusDays(2), 10, 22));

		TrendResponse response = service.refresh(id);

		assertThat(response.endDate()).isEqualTo(YESTERDAY);
		assertThat(response.rising()).isFalse();
	}

	@Test
	void 마지막_하루가_있으면_창을_앞당기지_않는다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 22));

		TrendResponse response = service.refresh(id);

		assertThat(response.endDate()).isEqualTo(YESTERDAY);
		assertThat(response.startDate()).isEqualTo(YESTERDAY.minusDays(55));
		assertThat(response.rising()).isTrue();
	}

	@Test
	void 신호_메모의_배수는_소수_첫째_자리에서_버린다() {
		TrendEvaluation e = TrendRule.evaluate(List.of(), YESTERDAY);
		TrendEvaluation shaped = new TrendEvaluation(e.start(), e.end(), e.recentStart(), 29.6, 10.0, 2.96, true,
				e.weeklyAverages());
		assertThat(TrendService.note(shaped)).endsWith("(2.9배)");
	}

	@Test
	void 한국_날짜_기준으로_기간을_정한다() {
		int id = menu("두쫀쿠", "dujjonku");
		clock.set(Instant.parse("2026-12-20T16:00:00Z")); // 서울 12-21 01:00
		service.refresh(id);
		assertThat(stub.calls().get(0).start()).isEqualTo(LocalDate.of(2026, 10, 25));
		assertThat(stub.calls().get(0).end()).isEqualTo(LocalDate.of(2026, 12, 20));
	}

	@Test
	void 날짜가_29일_뒤에는_다시_기록한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);

		clock.advance(Duration.ofDays(29));
		stub.willReturn(series(YESTERDAY.plusDays(29), 10, 40));
		TrendResponse response = service.refresh(id);

		assertThat(response.signalRecorded()).isTrue();
		assertThat(signalCount(id)).isEqualTo(2);
	}

	@Test
	void 운영자가_손으로_넣은_외부_수요_신호는_중복_판단에_넣지_않는다() {
		int id = menu("두쫀쿠", "dujjonku");
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', ?)",
				id, java.sql.Timestamp.from(NOW.minus(Duration.ofDays(1))));
		stub.willReturn(series(YESTERDAY, 10, 40));

		TrendResponse response = service.refresh(id);

		assertThat(response.signalRecorded()).isTrue();
		assertThat(signalCount(id)).isEqualTo(2);
	}

	@Test
	void 같은_기간_신호가_이미_있으면_기록하지_않고_기록_시각만_다시_채운다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);
		String lastSql = "select last_signal_observed_at::text from menu_trend_snapshots where menu_id = ?";
		String last = jdbc.queryForObject(lastSql, String.class, id);
		jdbc.update("update menu_trend_snapshots set last_signal_observed_at = null where menu_id = ?", id);

		TrendResponse response = service.refresh(id);

		assertThat(response.signalRecorded()).isFalse();
		assertThat(signalCount(id)).isEqualTo(1);
		assertThat(jdbc.queryForObject(lastSql, String.class, id)).isEqualTo(last);
	}

	@Test
	void 급상승_신호는_판정일부터_30일_동안_인정한다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willReturn(series(YESTERDAY, 10, 40));
		service.refresh(id);

		Instant judgedDay = Instant.parse("2026-12-19T15:00:00Z"); // 끝날 12-20 한국 자정
		SignalResponse signal = onlySignal(id);
		assertThat(signal.standing()).isEqualTo(SignalStanding.COUNTED);
		assertThat(signal.expiresAt()).isEqualTo(judgedDay.plus(Duration.ofDays(30)));
		clock.set(judgedDay.plus(Duration.ofDays(29)));
		assertThat(onlySignal(id).standing()).isEqualTo(SignalStanding.COUNTED);
		clock.set(judgedDay.plus(Duration.ofDays(30)));
		assertThat(onlySignal(id).standing()).isEqualTo(SignalStanding.EXPIRED);
	}

	SignalResponse onlySignal(int menuId) {
		List<SignalResponse> signals = menuService.detail(menuId).signals();
		assertThat(signals).hasSize(1);
		return signals.get(0);
	}

	@Test
	void 출처가_실패하면_아무것도_저장하지_않는다() {
		int id = menu("두쫀쿠", "dujjonku");
		stub.willFail(Reason.RATE_LIMITED);

		assertThatThrownBy(() -> service.refresh(id)).isInstanceOfSatisfying(TrendSourceException.class,
				e -> assertThat(e.reason()).isEqualTo(Reason.RATE_LIMITED));

		assertThat(snapshotCount(id)).isZero();
		assertThat(signalCount(id)).isZero();
	}

	@Test
	void 없는_메뉴면_404용_예외() {
		assertThatThrownBy(() -> service.refresh(9999)).isInstanceOf(MenuNotFoundException.class);
		assertThat(stub.calls()).isEmpty();
	}
}
