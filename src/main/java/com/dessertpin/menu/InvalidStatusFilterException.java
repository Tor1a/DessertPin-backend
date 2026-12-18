package com.dessertpin.menu;

public class InvalidStatusFilterException extends RuntimeException {

	public InvalidStatusFilterException(String value) {
		super("공개 목록에서 쓸 수 없는 상태값입니다: " + value);
	}
}
