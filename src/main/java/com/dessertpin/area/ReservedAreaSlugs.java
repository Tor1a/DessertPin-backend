package com.dessertpin.area;

import java.util.Set;

/** 상권 slug는 공개 화면의 첫 경로가 되므로 앱이 이미 쓰는 경로와 겹치면 안 된다. */
public final class ReservedAreaSlugs {

	private static final Set<String> RESERVED =
			Set.of("admin", "api", "internal", "menus", "search", "_next", "explore");

	private ReservedAreaSlugs() {
	}

	public static boolean contains(String slug) {
		return RESERVED.contains(slug);
	}
}
