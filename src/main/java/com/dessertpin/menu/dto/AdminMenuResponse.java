package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuStatus;
import java.time.Instant;

public record AdminMenuResponse(Integer id, String slug, String name, MenuStatus status, Instant detectedAt,
		Instant trendingAt) {

	public static AdminMenuResponse from(Menu m) {
		return new AdminMenuResponse(m.getId(), m.getSlug(), m.getName(), m.getStatus(), m.getDetectedAt(),
				m.getTrendingAt());
	}
}
