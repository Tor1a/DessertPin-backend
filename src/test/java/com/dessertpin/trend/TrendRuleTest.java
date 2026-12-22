package com.dessertpin.trend;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

class TrendRuleTest {

	static final LocalDate END = LocalDate.of(2026, 12, 20);
	static final LocalDate START = END.minusDays(55);

	/** 창의 첫날을 0번으로 하는 날짜 번호(0~55)별 값으로 56일 전체를 만든다. */
	static List<DailyRatio> series(IntToDoubleFunction valueOfDay) {
		List<DailyRatio> list = new ArrayList<>();
		for (int i = 0; i < 56; i++) {
			list.add(new DailyRatio(START.plusDays(i), valueOfDay.applyAsDouble(i)));
		}
		return list;
	}

	/** 앞 49일(기준 28일 포함)과 최근 7일을 각각 같은 값으로 채운다. */
	static List<DailyRatio> flat(double before, double recent) {
		return series(i -> i < 49 ? before : recent);
	}

	@Test
	void 마지막_7일과_그_앞_28일의_평균을_낸다() {
		// 0~20번(창 앞 21일)은 999, 21~48번(기준 28일)은 10+(i-21), 49~55번(최근 7일)은 100+(i-49)
		List<DailyRatio> data = series(i -> i < 21 ? 999 : i < 49 ? 10 + (i - 21) : 100 + (i - 49));
		TrendEvaluation e = TrendRule.evaluate(data, END);
		assertThat(e.recentAvg()).isEqualTo(103.0);
		assertThat(e.baselineAvg()).isEqualTo(23.5);
		assertThat(e.riseRatio()).isEqualTo(103.0 / 23.5);
		assertThat(e.rising()).isTrue();
	}

	@Test
	void 두_배_이상이면_급상승() {
		TrendEvaluation e = TrendRule.evaluate(flat(10, 20), END);
		assertThat(e.rising()).isTrue();
		assertThat(e.riseRatio()).isEqualTo(2.0);
	}

	@Test
	void 두_배_미만이면_아님() {
		TrendEvaluation e = TrendRule.evaluate(flat(10, 19.9), END);
		assertThat(e.rising()).isFalse();
		assertThat(e.riseRatio()).isLessThan(2.0);
	}

	@Test
	void 앞_28일이_0이고_최근이_있으면_급상승이고_배수는_null() {
		TrendEvaluation e = TrendRule.evaluate(flat(0, 5), END);
		assertThat(e.baselineAvg()).isZero();
		assertThat(e.rising()).isTrue();
		assertThat(e.riseRatio()).isNull();
	}

	@Test
	void 모두_0이면_급상승_아님() {
		TrendEvaluation e = TrendRule.evaluate(flat(0, 0), END);
		assertThat(e.rising()).isFalse();
		assertThat(e.riseRatio()).isNull();
	}

	@Test
	void 빠진_날은_0으로_센다() {
		TrendEvaluation e = TrendRule.evaluate(List.of(new DailyRatio(END.minusDays(2), 70)), END);
		assertThat(e.recentAvg()).isEqualTo(10.0);
		assertThat(e.baselineAvg()).isZero();
	}

	@Test
	void 창_밖의_날짜는_무시한다() {
		List<DailyRatio> data = new ArrayList<>(flat(10, 20));
		data.add(new DailyRatio(START.minusDays(1), 5000));
		data.add(new DailyRatio(END.plusDays(1), 5000));
		TrendEvaluation e = TrendRule.evaluate(data, END);
		assertThat(e.recentAvg()).isEqualTo(20.0);
		assertThat(e.baselineAvg()).isEqualTo(10.0);
		assertThat(e.weeklyAverages().get(0)).isEqualTo(10.0);
		assertThat(e.weeklyAverages().get(7)).isEqualTo(20.0);
	}

	@Test
	void 빈_목록이면_모두_0이고_급상승_아님() {
		TrendEvaluation e = TrendRule.evaluate(List.of(), END);
		assertThat(e.recentAvg()).isZero();
		assertThat(e.baselineAvg()).isZero();
		assertThat(e.rising()).isFalse();
		assertThat(e.weeklyAverages()).containsOnly(0.0).hasSize(8);
	}

	@Test
	void 주별_평균은_8개이고_오래된_주부터() {
		TrendEvaluation e = TrendRule.evaluate(series(i -> (i / 7 + 1) * 10), END);
		assertThat(e.weeklyAverages()).containsExactly(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0);
		assertThat(e.start()).isEqualTo(START);
		assertThat(e.end()).isEqualTo(END);
	}

	@Test
	void recentStart는_end에서_6일_전() {
		assertThat(TrendRule.evaluate(List.of(), END).recentStart()).isEqualTo(LocalDate.of(2026, 12, 14));
	}
}
