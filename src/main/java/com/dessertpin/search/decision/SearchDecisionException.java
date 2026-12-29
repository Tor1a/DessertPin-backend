package com.dessertpin.search.decision;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 검색어 처리 요청을 받을 수 없는 경우. */
@Getter
public class SearchDecisionException extends RuntimeException {

	private final HttpStatus status;
	private final String code;

	private SearchDecisionException(HttpStatus status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code;
	}

	static SearchDecisionException missing(String field) {
		return new SearchDecisionException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", field + " 값이 필요합니다.");
	}

	static SearchDecisionException invalidQuery() {
		return new SearchDecisionException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "요청 값이 올바르지 않습니다.");
	}

	static SearchDecisionException invalidAliasTarget() {
		return new SearchDecisionException(HttpStatus.BAD_REQUEST, "INVALID_ALIAS_TARGET",
				"보관한 메뉴에는 별칭을 연결할 수 없습니다.");
	}

	static SearchDecisionException notACandidate() {
		return new SearchDecisionException(HttpStatus.BAD_REQUEST, "NOT_A_CANDIDATE", "후보 메뉴에만 근거를 추가할 수 있습니다.");
	}

	static SearchDecisionException alreadyDecided() {
		return new SearchDecisionException(HttpStatus.CONFLICT, "ALREADY_DECIDED", "이미 처리한 검색어입니다.");
	}

	static SearchDecisionException notFound() {
		return new SearchDecisionException(HttpStatus.NOT_FOUND, "DECISION_NOT_FOUND", "처리 기록이 없는 검색어입니다.");
	}
}
