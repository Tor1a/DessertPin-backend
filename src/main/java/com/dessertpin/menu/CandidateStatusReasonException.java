package com.dessertpin.menu;

public class CandidateStatusReasonException extends RuntimeException {

	public CandidateStatusReasonException() {
		super("후보 메뉴에는 공개 사유를 달 수 없습니다");
	}
}
