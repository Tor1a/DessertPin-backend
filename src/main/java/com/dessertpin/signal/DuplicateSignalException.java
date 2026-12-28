package com.dessertpin.signal;

import java.time.LocalDate;
import java.time.ZoneId;

public class DuplicateSignalException extends RuntimeException {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	public DuplicateSignalException(MenuSignal existing) {
		super("이미 같은 근거가 기록되어 있습니다(신호 #" + existing.getId() + ", "
				+ InsufficientSignalsException.label(existing.getSignalType()) + ", "
				+ LocalDate.ofInstant(existing.getObservedAt(), KOREA) + ")");
	}
}
