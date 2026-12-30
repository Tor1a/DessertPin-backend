package com.dessertpin.store;

public enum StoreType {
	UNKNOWN, INDEPENDENT, CHAIN, CONVENIENCE;

	/** 지도에 올리고 조사하는 매장: 개인 매장과 체인 지점. 편의점은 브랜드 안내로만 다룬다. */
	public boolean isListed() {
		return this == INDEPENDENT || this == CHAIN;
	}
}
