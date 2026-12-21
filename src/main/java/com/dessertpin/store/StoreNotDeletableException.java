package com.dessertpin.store;

public class StoreNotDeletableException extends RuntimeException {

	public StoreNotDeletableException() {
		super("공개한 적이 있는 매장은 지울 수 없습니다.");
	}
}
