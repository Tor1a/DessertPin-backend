package com.dessertpin.discovery;

public class ClassifierException extends RuntimeException {

	/** TRANSPORT: 응답을 받지 못함(연결·시간 초과·5xx·비활성). BAD_CONTENT: 2xx를 받았지만 내용을 해석할 수 없음. */
	public enum Kind {
		TRANSPORT, BAD_CONTENT
	}

	private final Kind kind;

	public ClassifierException(String message) {
		this(message, Kind.TRANSPORT);
	}

	public ClassifierException(String message, Kind kind) {
		super(message);
		this.kind = kind;
	}

	public ClassifierException(String message, Kind kind, Throwable cause) {
		super(message, cause);
		this.kind = kind;
	}

	public Kind kind() {
		return kind;
	}
}
