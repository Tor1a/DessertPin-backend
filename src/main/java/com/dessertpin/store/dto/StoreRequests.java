package com.dessertpin.store.dto;

final class StoreRequests {

	private StoreRequests() {
	}

	/** 앞의 @ 하나와 공백을 뗀다. null은 그대로 둔다. */
	static String normalizeHandle(String handle) {
		if (handle == null) {
			return null;
		}
		String stripped = handle.strip();
		return stripped.startsWith("@") ? stripped.substring(1) : stripped;
	}

	/** 앞뒤 공백을 뗀다. null은 그대로 둔다. */
	static String normalizeUrl(String url) {
		return url == null ? null : url.strip();
	}
}
