package com.dessertpin.menu;

public class DuplicateMenuException extends RuntimeException {

	public DuplicateMenuException(String message) {
		super(message);
	}

	public DuplicateMenuException(String message, Throwable cause) {
		super(message, cause);
	}
}
