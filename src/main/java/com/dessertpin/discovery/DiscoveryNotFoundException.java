package com.dessertpin.discovery;

public class DiscoveryNotFoundException extends RuntimeException {

	public DiscoveryNotFoundException(Long id) {
		super("후보를 찾을 수 없습니다: " + id);
	}
}
