package com.dessertpin.menu;

public class MenuNotFoundException extends RuntimeException {

	public MenuNotFoundException(Integer id) {
		super("메뉴를 찾을 수 없습니다: " + id);
	}

	public MenuNotFoundException(String slug) {
		super("메뉴를 찾을 수 없습니다: " + slug);
	}
}
