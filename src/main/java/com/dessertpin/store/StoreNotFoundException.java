package com.dessertpin.store;

import java.util.UUID;

public class StoreNotFoundException extends RuntimeException {

	public StoreNotFoundException(UUID id) {
		super("매장을 찾을 수 없습니다: " + id);
	}
}
