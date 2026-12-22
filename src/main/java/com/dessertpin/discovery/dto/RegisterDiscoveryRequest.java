package com.dessertpin.discovery.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 새 메뉴로 등록할 때의 이름·slug. 제약은 {@code CreateMenuRequest}와 같다. */
public record RegisterDiscoveryRequest(
		@NotBlank @Size(max = 50) String name,
		@NotBlank @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug) {

	public RegisterDiscoveryRequest {
		name = name == null ? null : name.strip();
	}
}
