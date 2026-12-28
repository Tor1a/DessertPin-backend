package com.dessertpin.usage;

public enum UsageEventType {
	MENU_VIEW, AREA_MENU_VIEW, DIRECTIONS_CLICK, ORDER_CLICK, INSTAGRAM_CLICK;

	/** 매장에서 누른 구매 행동. */
	public boolean isClick() {
		return this == DIRECTIONS_CLICK || this == ORDER_CLICK || this == INSTAGRAM_CLICK;
	}
}
