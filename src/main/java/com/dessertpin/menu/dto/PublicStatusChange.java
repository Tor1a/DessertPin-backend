package com.dessertpin.menu.dto;

import com.dessertpin.menu.MenuStatus;
import com.dessertpin.menu.MenuStatusChange;
import java.time.Instant;

/** 공개 단계 이력 한 건. firstPublic은 후보에서 처음 공개된 전이다. */
public record PublicStatusChange(MenuStatus status, Instant changedAt, String reason, boolean firstPublic) {

	public static PublicStatusChange from(MenuStatusChange change) {
		return new PublicStatusChange(change.getToStatus(), change.getChangedAt(), change.getPublicReason(),
				change.getFromStatus() == MenuStatus.CANDIDATE);
	}
}
