package com.dessertpin.recheck;

public class BlogRecheckDisabledException extends RuntimeException {

	public BlogRecheckDisabledException() {
		super("블로그 자동 재확인이 꺼져 있습니다.");
	}
}
