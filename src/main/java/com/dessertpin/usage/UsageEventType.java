package com.dessertpin.usage;

public enum UsageEventType {
	MENU_VIEW, AREA_MENU_VIEW, DIRECTIONS_CLICK, ORDER_CLICK, INSTAGRAM_CLICK, FAVORITE_ADD, FAVORITE_REMOVE;

	/** 관심 저장·해제. 대상(메뉴·상권·매장)과 방문자 번호를 저장하지 않고 횟수만 센다. */
	public boolean isFavorite() {
		return this == FAVORITE_ADD || this == FAVORITE_REMOVE;
	}

	/** 매장에서 누른 구매 행동. */
	public boolean isClick() {
		return this == DIRECTIONS_CLICK || this == ORDER_CLICK || this == INSTAGRAM_CLICK;
	}
}
