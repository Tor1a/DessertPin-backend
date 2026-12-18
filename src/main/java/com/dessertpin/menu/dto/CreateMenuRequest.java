package com.dessertpin.menu.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateMenuRequest(
		@NotBlank @Size(max = 50) String name,
		@NotBlank @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug) {

	/** 이름 앞뒤 공백은 검증 전에 잘라낸다. */
	public CreateMenuRequest {
		name = name == null ? null : name.strip();
	}
}
