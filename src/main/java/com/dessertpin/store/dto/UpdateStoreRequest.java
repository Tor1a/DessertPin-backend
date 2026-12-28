package com.dessertpin.store.dto;

import com.dessertpin.store.CheckTier;
import com.dessertpin.store.StoreStatus;
import com.dessertpin.store.StoreType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 보낸 필드만 반영한다. null이거나 없는 필드는 그대로 두고, instagramHandle과 orderUrl은 빈 문자열이면 지운다. */
public record UpdateStoreRequest(
		@Size(min = 1, max = 80) String name,
		@Size(min = 1, max = 200) String address,
		@DecimalMin("-90") @DecimalMax("90") Double lat,
		@DecimalMin("-180") @DecimalMax("180") Double lng,
		@Pattern(regexp = "^([A-Za-z0-9._]{1,30})?$") String instagramHandle,
		@Size(max = 2000) @Pattern(regexp = "^(https?://\\S+)?$") String orderUrl,
		StoreType storeType,
		CheckTier checkTier,
		StoreStatus status,
		Boolean published,
		List<@NotNull Integer> areaIds) {

	public UpdateStoreRequest {
		name = name == null ? null : name.strip();
		address = address == null ? null : address.strip();
		instagramHandle = StoreRequests.normalizeHandle(instagramHandle);
		orderUrl = StoreRequests.normalizeUrl(orderUrl);
	}
}
