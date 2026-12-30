package com.dessertpin.survey;

/** 조사 할 일에 든 까닭. 응답에는 이 순서로 담는다. */
public enum TodoReason {
	/** 유행 메뉴의 판매 기록이 최근 14일 안에 자동으로 숨겨졌고 그 뒤 사람이 조사하지 않았다. */
	AUTO_HIDDEN,
	/** 손님 제보로 열린 재확인 요청이 있다. */
	REPORT,
	/** 조사 주기를 FREQUENT로 둔 매장의 기한이 지났다. */
	FREQUENT
}
