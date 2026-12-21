package com.dessertpin.signal;

public class SignalNotFoundException extends RuntimeException {

	public SignalNotFoundException(Long id) {
		super("신호를 찾을 수 없습니다: " + id);
	}
}
