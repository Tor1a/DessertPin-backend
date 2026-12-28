package com.dessertpin.report;

public class InvalidReportException extends RuntimeException {

	public InvalidReportException() {
		super("요청 값이 올바르지 않습니다.");
	}
}
