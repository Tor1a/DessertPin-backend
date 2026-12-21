package com.dessertpin.signal;

public enum SignalType {
	SUPPLY, EXTERNAL_DEMAND, INTERNAL_DEMAND, OBSERVATION;

	/** 같은 출처를 여러 번 인용해도 한 건으로 세어야 해서, 서로 다른 출처가 2곳 이상 필요한 종류. */
	public boolean needsSourceKey() {
		return this == SUPPLY || this == OBSERVATION;
	}
}
