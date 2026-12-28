package com.dessertpin.store.dto;

import com.dessertpin.area.Area;
import com.dessertpin.store.CheckTier;
import com.dessertpin.store.Store;
import com.dessertpin.store.StoreStatus;
import com.dessertpin.store.StoreType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminStoreResponse(UUID id, String name, String address, double lat, double lng,
		String instagramHandle, String orderUrl, StoreType storeType, CheckTier checkTier, StoreStatus status,
		boolean published, boolean everPublished, Instant lastCheckedAt, List<Integer> areaIds) {

	public static AdminStoreResponse from(Store s) {
		return new AdminStoreResponse(s.getId(), s.getName(), s.getAddress(), s.getLat(), s.getLng(),
				s.getInstagramHandle(), s.getOrderUrl(), s.getStoreType(), s.getCheckTier(), s.getStatus(),
				s.isPublished(), s.isEverPublished(), s.getLastCheckedAt(), s.getAreas().stream().map(Area::getId).sorted().toList());
	}
}
