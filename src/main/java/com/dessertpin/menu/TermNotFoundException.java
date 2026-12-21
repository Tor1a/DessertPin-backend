package com.dessertpin.menu;

public class TermNotFoundException extends RuntimeException {

	public TermNotFoundException(Long id) {
		super("표기를 찾을 수 없습니다: " + id);
	}
}
