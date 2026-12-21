package com.dessertpin.trend;

import java.time.LocalDate;
import java.util.List;

/** 급상승 판정 결과. weeklyAverages는 8개이고 오래된 주부터 담는다. */
public record TrendEvaluation(LocalDate start, LocalDate end, LocalDate recentStart, double recentAvg,
		double baselineAvg, Double riseRatio, boolean rising, List<Double> weeklyAverages) {
}
