package com.dessertpin.signal;

import java.time.Duration;

public enum SignalType {
	SUPPLY, EXTERNAL_DEMAND, INTERNAL_DEMAND, OBSERVATION;

	/** 같은 출처를 여러 번 인용해도 한 건으로 세어야 해서, 서로 다른 출처가 2곳 이상 필요한 종류. */
	public boolean needsSourceKey() {
		return this == SUPPLY || this == OBSERVATION;
	}

	/** 관찰 시각부터 승격 근거로 인정하는 기간. 운영하며 조정한다. */
	public Duration validity() {
		return Duration.ofDays(this == SUPPLY ? 60 : 30);
	}
}
