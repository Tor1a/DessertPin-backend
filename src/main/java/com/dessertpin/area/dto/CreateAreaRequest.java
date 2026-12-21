package com.dessertpin.area.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAreaRequest(
		@NotBlank @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
		@NotBlank @Size(max = 50) String name,
		@NotNull @DecimalMin("-90") @DecimalMax("90") Double centerLat,
		@NotNull @DecimalMin("-180") @DecimalMax("180") Double centerLng) {

	public CreateAreaRequest {
		name = name == null ? null : name.strip();
	}
}
