package com.dessertpin.survey;

import java.util.UUID;

public class StoreNotSurveyableException extends RuntimeException {

	public StoreNotSurveyableException(UUID id) {
		super("조사할 수 없는 매장입니다(개인 매장이나 체인 지점이고 영업 중이어야 합니다): " + id);
	}
}
