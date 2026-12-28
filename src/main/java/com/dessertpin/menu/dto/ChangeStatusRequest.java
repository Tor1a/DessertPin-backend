package com.dessertpin.menu.dto;

import com.dessertpin.menu.MenuStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 공개 사유는 선택이다. 앞뒤 공백을 지우고, 빈 값은 null로 둔다. */
public record ChangeStatusRequest(@NotNull MenuStatus status, @Size(max = 100) String publicReason) {

	public ChangeStatusRequest {
		publicReason = publicReason == null || publicReason.isBlank() ? null : publicReason.strip();
	}
}
