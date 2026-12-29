package com.dessertpin.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** reason은 REJECT에서, storeId는 매장이 없는 제보를 ACCEPT할 때만 쓴다. */
public record ReportDecisionRequest(
		@NotBlank @Size(max = ReportDecisionRequest.MAX_KEY_LENGTH) String key,
		@NotNull Action action,
		@Size(max = 200) @Pattern(regexp = "[^\\x00]*") String reason,
		UUID storeId) {

	/** 묶음 키의 이름은 NFKC로 늘어난다. 50자 이름은 가장 길게 900자가 되고 앞부분을 더해도 이 안이다. */
	static final int MAX_KEY_LENGTH = 1000;

	public enum Action {
		ACCEPT, REJECT
	}

	public ReportDecisionRequest {
		reason = reason == null ? null : reason.strip();
	}
}
