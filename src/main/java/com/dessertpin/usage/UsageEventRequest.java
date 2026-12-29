package com.dessertpin.usage;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** publicStoreCount는 받기만 하고 쓰지 않는다. 저장하는 값은 서버가 계산한다. */
public record UsageEventRequest(@NotNull UUID visitorId, @NotNull UsageEventType type, @Size(max = 100) String menuSlug,
		@Size(max = 100) String areaSlug, UUID storeId, Integer publicStoreCount) {

	@AssertTrue
	boolean isMenuSlugPresentUnlessFavorite() {
		return type == null || type.isFavorite() || (menuSlug != null && !menuSlug.isBlank());
	}

	@AssertTrue
	boolean isAreaSlugPresentForAreaView() {
		return type != UsageEventType.AREA_MENU_VIEW || (areaSlug != null && !areaSlug.isBlank());
	}

	@AssertTrue
	boolean isStoreIdPresentForClick() {
		return type == null || !type.isClick() || storeId != null;
	}
}
