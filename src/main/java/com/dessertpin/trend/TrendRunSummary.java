package com.dessertpin.trend;

/** 예약 작업 한 번의 결과. skipped는 키가 없어 아무것도 조회하지 않은 경우. */
public record TrendRunSummary(int targets, int refreshed, int signalsRecorded, int failed, boolean skipped,
		boolean stoppedByRateLimit, boolean stoppedByAuthFailure) {
}
