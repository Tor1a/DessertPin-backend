package com.dessertpin.area;

public class DuplicateAreaException extends RuntimeException {

	public DuplicateAreaException(String message) {
		super(message);
	}

	public DuplicateAreaException(String message, Throwable cause) {
		super(message, cause);
	}
}
