package com.dessertpin.menu.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 보낸 필드만 바꾼다. null이면 그대로 둔다. */
public record UpdateMenuRequest(
		@Size(min = 1, max = 50) String name,
		@Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug) {

	public UpdateMenuRequest {
		name = name == null ? null : name.strip();
	}
}
