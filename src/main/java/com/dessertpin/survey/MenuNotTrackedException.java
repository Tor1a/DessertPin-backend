package com.dessertpin.survey;

public class MenuNotTrackedException extends RuntimeException {

	public MenuNotTrackedException(Integer id) {
		super("조사할 수 없는 메뉴입니다: " + id);
	}
}
