package com.dessertpin.discovery;

public class DiscoveryAlreadyDecidedException extends RuntimeException {

	public DiscoveryAlreadyDecidedException() {
		super("이미 결정된 후보입니다.");
	}
}
