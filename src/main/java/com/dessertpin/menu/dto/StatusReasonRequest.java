package com.dessertpin.menu.dto;

import jakarta.validation.constraints.Size;

/** 앞뒤 공백을 지운다. 빈 값이나 null은 사유를 지운다. */
public record StatusReasonRequest(@Size(max = 100) String publicReason) {

	public StatusReasonRequest {
		publicReason = publicReason == null || publicReason.isBlank() ? null : publicReason.strip();
	}
}
