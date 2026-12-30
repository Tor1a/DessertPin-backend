package com.dessertpin.trend;

public class TrendSourceException extends RuntimeException {

	public enum Reason { UNAVAILABLE, RATE_LIMITED, DAILY_QUOTA, AUTH_FAILED, FAILED }

	private final Reason reason;

	public TrendSourceException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	public TrendSourceException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}
}
