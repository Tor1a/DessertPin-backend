package com.dessertpin.place.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** trending은 홈 맨 위의 유행 디저트 목록이다. 판매 매장이 많은 순, 같으면 유행 시작 최신순. */
public record HomeResponse(List<NewlyTrending> newlyTrending, List<AreaArrivals> arrivals, List<MenuRef> tracking,
		List<TrendingMenu> trending) {

	public record NewlyTrending(String slug, String name, Instant trendingAt) {
	}

	public record AreaArrivals(String areaSlug, String areaName, List<ArrivalEntry> entries) {
	}

	/** date는 그 매장들이 이 메뉴를 처음 공개한 한국 날짜다. */
	public record ArrivalEntry(LocalDate date, String menuSlug, String menuName, int storeCount) {
	}

	public record MenuRef(String slug, String name) {
	}

	/** storeCount는 상권과 무관한 공개 판매 매장 수, areaCount는 판매 매장이 있는 상권 수, areas는 매장이 많은 상권 3곳이다. */
	public record TrendingMenu(String slug, String name, Instant trendingAt, int storeCount, int areaCount,
			List<AreaStoreCount> areas) {
	}

	public record AreaStoreCount(String slug, String name, int storeCount) {
	}
}
