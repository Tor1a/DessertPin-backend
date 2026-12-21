package com.dessertpin.menu;

public class MenuNotDeletableException extends RuntimeException {

	public MenuNotDeletableException() {
		super("공개된 적이 있는 메뉴는 지울 수 없습니다. 보관 상태로 바꾸세요.");
	}
}
