package com.dessertpin.survey;

import java.util.UUID;

public class CheckSessionConflictException extends RuntimeException {

	public CheckSessionConflictException(UUID id) {
		super("다른 매장에서 이미 쓴 조사 번호입니다: " + id);
	}
}
