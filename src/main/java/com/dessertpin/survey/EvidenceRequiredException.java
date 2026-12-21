package com.dessertpin.survey;

public class EvidenceRequiredException extends RuntimeException {

	public EvidenceRequiredException(Integer menuId) {
		super("근거가 필요합니다. 메뉴: " + menuId);
	}
}
