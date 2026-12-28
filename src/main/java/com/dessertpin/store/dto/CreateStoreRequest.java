package com.dessertpin.store.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateStoreRequest(
		@NotBlank @Size(max = 80) String name,
		@NotBlank @Size(max = 200) String address,
		@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
		@NotNull @DecimalMin("-180") @DecimalMax("180") Double lng,
		@Pattern(regexp = "^[A-Za-z0-9._]{1,30}$") String instagramHandle,
		@Size(max = 2000) @Pattern(regexp = "^(https?://\\S+)?$") String orderUrl,
		List<@NotNull Integer> areaIds) {

	/** 이름 앞뒤 공백과 계정 앞의 @는 검증 전에 떼고, 빈 계정과 빈 링크는 없는 것으로 본다. */
	public CreateStoreRequest {
		name = name == null ? null : name.strip();
		address = address == null ? null : address.strip();
		instagramHandle = StoreRequests.normalizeHandle(instagramHandle);
		if (instagramHandle != null && instagramHandle.isEmpty()) {
			instagramHandle = null;
		}
		orderUrl = StoreRequests.normalizeUrl(orderUrl);
		if (orderUrl != null && orderUrl.isEmpty()) {
			orderUrl = null;
		}
	}
}
