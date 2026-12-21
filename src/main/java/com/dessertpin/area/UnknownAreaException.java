package com.dessertpin.area;

/** 매장에 지정한 상권 id가 없다. 요청 값 오류(400)로 다룬다. */
public class UnknownAreaException extends RuntimeException {

	public UnknownAreaException(String message) {
		super(message);
	}
}
