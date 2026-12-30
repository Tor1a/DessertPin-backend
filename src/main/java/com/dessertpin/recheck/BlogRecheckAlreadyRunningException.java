package com.dessertpin.recheck;

public class BlogRecheckAlreadyRunningException extends RuntimeException {

	public BlogRecheckAlreadyRunningException() {
		super("이미 실행 중입니다.");
	}
}
