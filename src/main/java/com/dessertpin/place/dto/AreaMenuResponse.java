package com.dessertpin.place.dto;

import com.dessertpin.menu.MenuStatus;
import java.time.Instant;
import java.util.List;

public record AreaMenuResponse(AreaInfo area, MenuInfo menu, List<PublicStore> stores, List<ChainNote> chainNotes,
		Nearest nearest, List<AreaCount> otherAreas) {

	public record AreaInfo(String slug, String name, double centerLat, double centerLng) {
	}

	public record MenuInfo(String slug, String name, MenuStatus status, Instant trendingAt) {
	}

	/** areaName은 상권이 없는 매장이면 null이다. */
	public record Nearest(String storeName, String areaName) {
	}
}
