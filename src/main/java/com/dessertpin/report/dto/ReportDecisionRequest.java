package com.dessertpin.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** reason은 REJECT에서, storeId는 매장이 없는 제보를 ACCEPT할 때만 쓴다. */
public record ReportDecisionRequest(
		@NotBlank @Size(max = 200) String key,
		@NotNull Action action,
		@Size(max = 200) @Pattern(regexp = "[^\\x00]*") String reason,
		UUID storeId) {

	public enum Action {
		ACCEPT, REJECT
	}

	public ReportDecisionRequest {
		reason = reason == null ? null : reason.strip();
	}
}
