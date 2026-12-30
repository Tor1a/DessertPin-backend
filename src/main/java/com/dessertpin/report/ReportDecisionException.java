package com.dessertpin.report;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 제보 처리 요청을 받을 수 없는 경우. */
@Getter
public class ReportDecisionException extends RuntimeException {

	private final HttpStatus status;
	private final String code;

	private ReportDecisionException(HttpStatus status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code;
	}

	static ReportDecisionException reasonRequired() {
		return new ReportDecisionException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "reason 값이 필요합니다.");
	}

	static ReportDecisionException storeRequired() {
		return new ReportDecisionException(HttpStatus.BAD_REQUEST, "STORE_REQUIRED", "연결할 매장을 골라 주세요.");
	}

	static ReportDecisionException storeNotSurveyable() {
		return new ReportDecisionException(HttpStatus.BAD_REQUEST, "STORE_NOT_SURVEYABLE",
				"영업 중인 개인 매장이나 체인 지점만 승인할 수 있습니다. 승인할 수 없으면 반려해 주세요.");
	}

	static ReportDecisionException menuArchived() {
		return new ReportDecisionException(HttpStatus.BAD_REQUEST, "MENU_ARCHIVED",
				"보관한 메뉴의 제보는 승인할 수 없습니다. 반려해 주세요.");
	}

	static ReportDecisionException alreadyDecided() {
		return new ReportDecisionException(HttpStatus.CONFLICT, "ALREADY_DECIDED", "이미 처리한 제보입니다.");
	}
}
