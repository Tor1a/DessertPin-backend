package com.dessertpin.survey;

import com.dessertpin.store.CheckTier;
import java.time.Duration;

/** 등재·숨김·조사 주기의 제안값. 운영하며 조정한다. */
public final class ListingPolicy {

	/** 근거 게시물이 이만큼보다 오래됐으면 새로 등재하지 않는다. */
	public static final int EVIDENCE_MAX_AGE_DAYS = 30;

	/** 자동 숨김이 조사 할 일에 머무는 기간. */
	public static final Duration AUTO_HIDDEN_TODO_WINDOW = Duration.ofDays(14);

	public static final Duration FREQUENT = Duration.ofHours(60);
	public static final Duration WEEKLY = Duration.ofDays(7);
	public static final Duration MONTHLY = Duration.ofDays(28);

	private ListingPolicy() {
	}

	public static Duration intervalOf(CheckTier tier) {
		return switch (tier) {
			case FREQUENT -> FREQUENT;
			case WEEKLY -> WEEKLY;
			case MONTHLY -> MONTHLY;
		};
	}
}
