package com.dessertpin.place;

public class InvalidUpdatesRequestException extends RuntimeException {

	public InvalidUpdatesRequestException() {
		super("요청 값이 올바르지 않습니다.");
	}
}
