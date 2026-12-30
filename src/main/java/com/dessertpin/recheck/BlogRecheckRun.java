package com.dessertpin.recheck;

import java.time.Instant;

/** 블로그 자동 재확인 실행 1회의 기록. error는 멈춘 까닭(NAVER_KEY_MISSING, AUTH_FAILED, TOO_MANY_ERRORS 등). */
public record BlogRecheckRun(long id, Instant startedAt, Instant finishedAt, int attempted, int verified,
		int hidden, int revived, int searches, boolean quotaHit, String error) {
}
