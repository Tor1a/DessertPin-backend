package com.dessertpin.search.decision;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** name·slug는 REGISTERED, menuId는 ALIASED·EVIDENCE에서만 쓴다. 이름·slug 제약은 {@code CreateMenuRequest}와 같다. */
public record SearchDecisionRequest(
		@NotBlank @Size(max = SearchDecisionRequest.MAX_QUERY_LENGTH) String query,
		@NotNull SearchDecisionAction action,
		@Size(max = 50) String name,
		@Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
		Integer menuId) {

	static final int MAX_QUERY_LENGTH = 50;

	public SearchDecisionRequest {
		name = name == null ? null : name.strip();
	}
}
