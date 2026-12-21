package com.dessertpin.menu;

public class DuplicateTermException extends RuntimeException {

	public DuplicateTermException(String message) {
		super(message);
	}

	public DuplicateTermException(String message, Throwable cause) {
		super(message, cause);
	}
}
