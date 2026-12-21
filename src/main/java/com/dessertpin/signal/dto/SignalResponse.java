package com.dessertpin.signal.dto;

import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.SignalType;
import java.time.Instant;

public record SignalResponse(Long id, SignalType signalType, String sourceKey, String evidenceUrl, String note,
		Instant observedAt) {

	public static SignalResponse from(MenuSignal s) {
		return new SignalResponse(s.getId(), s.getSignalType(), s.getSourceKey(), s.getEvidenceUrl(), s.getNote(),
				s.getObservedAt());
	}
}
