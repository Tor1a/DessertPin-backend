package com.dessertpin.signal;

import java.util.List;
import java.util.stream.Collectors;

public class InsufficientSignalsException extends RuntimeException {

	public InsufficientSignalsException(List<SignalType> qualified) {
		super("서로 다른 종류의 신호가 " + PromotionRule.REQUIRED_TYPES + "종 이상 필요합니다. 현재 인정된 신호: "
				+ (qualified.isEmpty() ? "없음" : qualified.stream().map(Enum::name).collect(Collectors.joining(", "))));
	}
}
