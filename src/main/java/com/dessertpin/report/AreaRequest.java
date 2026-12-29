package com.dessertpin.report;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** 형식 검사만 한다. 상권·메뉴가 맞는지는 AreaRequestService가 본다. */
public record AreaRequest(@NotNull UUID visitorId, @NotBlank @Size(max = 100) String areaSlug,
		@NotBlank @Size(max = 100) String menuSlug) {

	@AssertTrue
	boolean isSlugWithoutNul() {
		return (areaSlug == null || areaSlug.indexOf('\0') < 0) && (menuSlug == null || menuSlug.indexOf('\0') < 0);
	}
}
