package com.dessertpin.survey;

import java.util.UUID;

public class StoreMenuNotFoundException extends RuntimeException {

	public StoreMenuNotFoundException(UUID id) {
		super("판매 관계를 찾을 수 없습니다: " + id);
	}
}
