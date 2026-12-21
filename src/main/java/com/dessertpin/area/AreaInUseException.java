package com.dessertpin.area;

public class AreaInUseException extends RuntimeException {

	public AreaInUseException(int storeCount) {
		super("이 상권에 속한 매장이 " + storeCount + "곳 있습니다.");
	}

	public AreaInUseException(String message) {
		super(message);
	}
}
