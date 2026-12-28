package com.dessertpin.signal.dto;

import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.signal.SignalStanding;
import com.dessertpin.signal.SignalType;
import java.time.Instant;

/** standing·expiresAt·duplicateOfId는 메뉴 상세에서만 채운다. 저장 직후 응답에서는 null이다. */
public record SignalResponse(Long id, SignalType signalType, String sourceKey, String evidenceUrl, String note,
		Instant observedAt, SignalStanding standing, Instant expiresAt, Long duplicateOfId) {

	public static SignalResponse from(MenuSignal s) {
		return of(s, null, null, null);
	}

	public static SignalResponse from(PromotionRule.Judged j) {
		return of(j.signal(), j.standing(), j.expiresAt(), j.duplicateOfId());
	}

	private static SignalResponse of(MenuSignal s, SignalStanding standing, Instant expiresAt, Long duplicateOfId) {
		return new SignalResponse(s.getId(), s.getSignalType(), s.getSourceKey(), s.getEvidenceUrl(), s.getNote(),
				s.getObservedAt(), standing, expiresAt, duplicateOfId);
	}
}
