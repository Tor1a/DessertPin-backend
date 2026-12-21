package com.dessertpin.survey;

public class EvidenceTooOldException extends RuntimeException {

	public EvidenceTooOldException(Integer menuId) {
		super("근거 게시물이 너무 오래됐습니다. 메뉴: " + menuId);
	}
}
