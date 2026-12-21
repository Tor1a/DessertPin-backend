package com.dessertpin.menu;

public enum TermRelation {
	/** 같은 메뉴를 가리키는 다른 표기. 메뉴 하나에만 연결된다. */
	ALIAS,
	/** 관련 브랜드. 여러 메뉴에 연결될 수 있다. */
	RELATED_BRAND
}
