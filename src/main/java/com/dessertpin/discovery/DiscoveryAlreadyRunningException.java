package com.dessertpin.discovery;

public class DiscoveryAlreadyRunningException extends RuntimeException {

	public DiscoveryAlreadyRunningException() {
		super("이미 실행 중입니다.");
	}
}
