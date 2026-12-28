package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuStatus;
import java.time.Instant;

public record PublicMenuResponse(String slug, String name, MenuStatus status, Instant trendingAt) {

	public static PublicMenuResponse from(Menu m) {
		return new PublicMenuResponse(m.getSlug(), m.getName(), m.getStatus(), m.getTrendingAt());
	}
}
