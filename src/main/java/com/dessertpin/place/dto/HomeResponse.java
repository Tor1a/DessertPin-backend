package com.dessertpin.place.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record HomeResponse(List<NewlyTrending> newlyTrending, List<AreaArrivals> arrivals, List<MenuRef> tracking) {

	public record NewlyTrending(String slug, String name, Instant trendingAt) {
	}

	public record AreaArrivals(String areaSlug, String areaName, List<ArrivalEntry> entries) {
	}

	/** date는 그 매장들이 이 메뉴를 처음 공개한 한국 날짜다. */
	public record ArrivalEntry(LocalDate date, String menuSlug, String menuName, int storeCount) {
	}

	public record MenuRef(String slug, String name) {
	}
}
