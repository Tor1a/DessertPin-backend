package com.dessertpin.menu.photo;

public class InvalidPhotoException extends RuntimeException {

	/** 서블릿 multipart 제한과 서비스 검사가 같은 문구를 쓴다. */
	public static final String TOO_LARGE = "사진은 2MB 이하여야 합니다";

	public InvalidPhotoException(String message) {
		super(message);
	}
}
