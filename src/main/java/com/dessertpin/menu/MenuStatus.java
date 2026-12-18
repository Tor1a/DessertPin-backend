package com.dessertpin.menu;

import java.util.EnumSet;
import java.util.Set;

public enum MenuStatus {
	CANDIDATE, TRENDING, STEADY, FADING, ARCHIVED;

	public boolean canTransitionTo(MenuStatus next) {
		return allowedNext().contains(next);
	}

	/** 공개 목록에 나오는 상태. */
	public boolean isPublicListed() {
		return this == TRENDING || this == STEADY || this == FADING;
	}

	/** 공개 페이지가 있는 상태. CANDIDATE만 없다. */
	public boolean hasPublicPage() {
		return this != CANDIDATE;
	}

	private Set<MenuStatus> allowedNext() {
		return switch (this) {
			case CANDIDATE -> EnumSet.of(TRENDING);
			case TRENDING -> EnumSet.of(STEADY, FADING);
			case STEADY -> EnumSet.of(FADING);
			case FADING -> EnumSet.of(ARCHIVED, TRENDING);
			case ARCHIVED -> EnumSet.of(TRENDING);
		};
	}
}
