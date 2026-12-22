package com.dessertpin.trend.dto;

import com.dessertpin.trend.MenuTrendSnapshot;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record TrendResponse(String source, Instant fetchedAt, LocalDate startDate, LocalDate endDate,
		double recentAvg, double baselineAvg, Double riseRatio, boolean rising, List<Double> weeklyAverages,
		List<String> keywords, boolean signalRecorded) {

	public static TrendResponse from(MenuTrendSnapshot s, boolean signalRecorded) {
		return new TrendResponse(s.getSource(), s.getFetchedAt(), s.getStartDate(), s.getEndDate(), s.getRecentAvg(),
				s.getBaselineAvg(), s.getRiseRatio(), s.isRising(), List.copyOf(s.getWeeklyAverages()),
				List.copyOf(s.getKeywords()), signalRecorded);
	}
}
