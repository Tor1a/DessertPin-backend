package com.dessertpin.survey;

import com.dessertpin.store.Store;
import java.time.Instant;

/** 조사 기한의 정의. 조사 화면과 대시보드가 함께 쓴다. */
public final class SurveyDue {

	private SurveyDue() {
	}

	/** 마지막 조사 시각에 조사 주기를 더한 시각. 미조사면 null. */
	public static Instant dueAt(Store store) {
		Instant last = store.getLastCheckedAt();
		return last == null ? null : last.plus(ListingPolicy.intervalOf(store.getCheckTier()));
	}

	/** 미조사이거나 기한이 지금이거나 지났으면 true. */
	public static boolean isDue(Store store, Instant now) {
		Instant due = dueAt(store);
		return due == null || !due.isAfter(now);
	}
}
