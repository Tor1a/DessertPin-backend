package com.dessertpin.menu.chain;

public class DuplicateChainBrandException extends RuntimeException {

	public DuplicateChainBrandException(String brandName, Throwable cause) {
		super("이미 등록된 브랜드입니다: " + brandName, cause);
	}
}
