package com.dessertpin.area.dto;

import com.dessertpin.area.Area;

public record AreaResponse(Integer id, String slug, String name, double centerLat, double centerLng) {

	public static AreaResponse from(Area a) {
		return new AreaResponse(a.getId(), a.getSlug(), a.getName(), a.getCenterLat(), a.getCenterLng());
	}
}
