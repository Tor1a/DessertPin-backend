package com.dessertpin.trend;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** 급상승 판정 규칙. 최근 7일 평균이 그 앞 28일 평균의 2배 이상이면 급상승이다. */
public final class TrendRule {

	public static final int WINDOW_DAYS = 56, RECENT_DAYS = 7, BASELINE_DAYS = 28;
	public static final double RISE_THRESHOLD = 2.0;

	private TrendRule() {
	}

	/** end는 창의 마지막 날. 창 밖의 값은 무시하고, 없는 날은 0으로 본다. */
	public static TrendEvaluation evaluate(List<DailyRatio> series, LocalDate end) {
		LocalDate start = end.minusDays(WINDOW_DAYS - 1);
		double[] days = new double[WINDOW_DAYS];
		for (DailyRatio r : series) {
			long offset = ChronoUnit.DAYS.between(start, r.date());
			if (offset >= 0 && offset < WINDOW_DAYS) {
				days[(int) offset] = r.ratio();
			}
		}
		int recentFrom = WINDOW_DAYS - RECENT_DAYS;
		double recentAvg = average(days, recentFrom, WINDOW_DAYS);
		double baselineAvg = average(days, recentFrom - BASELINE_DAYS, recentFrom);
		Double riseRatio = baselineAvg == 0 ? null : recentAvg / baselineAvg;
		boolean rising = recentAvg > 0 && (baselineAvg == 0 || recentAvg / baselineAvg >= RISE_THRESHOLD);
		List<Double> weekly = new ArrayList<>();
		for (int from = 0; from < WINDOW_DAYS; from += 7) {
			weekly.add(average(days, from, from + 7));
		}
		return new TrendEvaluation(start, end, end.minusDays(RECENT_DAYS - 1), recentAvg, baselineAvg, riseRatio,
				rising, List.copyOf(weekly));
	}

	private static double average(double[] days, int from, int toExclusive) {
		double sum = 0;
		for (int i = from; i < toExclusive; i++) {
			sum += days[i];
		}
		return sum / (toExclusive - from);
	}
}
