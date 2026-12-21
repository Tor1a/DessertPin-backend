package com.dessertpin.survey.dto;

import com.dessertpin.survey.HiddenReason;
import com.dessertpin.survey.StoreMenu;
import java.time.Instant;
import java.util.UUID;

public record StoreMenuResponse(UUID id, UUID storeId, int menuId, boolean active, HiddenReason hiddenReason,
		Instant lastVerifiedAt) {

	public static StoreMenuResponse from(StoreMenu sm) {
		return new StoreMenuResponse(sm.getId(), sm.getStoreId(), sm.getMenuId(), sm.isActive(),
				sm.getHiddenReason(), sm.getLastVerifiedAt());
	}
}
