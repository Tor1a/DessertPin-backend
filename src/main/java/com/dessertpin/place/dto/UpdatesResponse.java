package com.dessertpin.place.dto;

import com.dessertpin.place.dto.HomeResponse.MenuRef;
import java.time.Instant;
import java.util.List;

/** areas와 menus는 요청한 것 중 지금 공개된 것이다. since가 없으면 items는 비어 있다. */
public record UpdatesResponse(List<AreaRef> areas, List<MenuRef> menus, Instant since, List<UpdateItem> items,
		int total) {

	public record UpdateItem(String areaSlug, String areaName, String menuSlug, String menuName, int storeCount,
			Instant latestAt) {
	}
}
