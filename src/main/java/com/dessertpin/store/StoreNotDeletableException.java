package com.dessertpin.store;

public class StoreNotDeletableException extends RuntimeException {

	public StoreNotDeletableException() {
		super("공개 중인 매장은 지울 수 없습니다. 먼저 공개를 끄세요.");
	}
}
