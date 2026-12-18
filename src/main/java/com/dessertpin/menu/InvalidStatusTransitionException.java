package com.dessertpin.menu;

public class InvalidStatusTransitionException extends RuntimeException {

	public InvalidStatusTransitionException(MenuStatus from, MenuStatus to) {
		super("허용되지 않는 상태 전이입니다: " + from + " -> " + to);
	}
}
