package com.dessertpin.signal.dto;

import com.dessertpin.signal.SignalType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateSignalRequest(
		@NotNull SignalType signalType,
		@Size(max = 200) String sourceKey,
		@Size(max = 2000) @Pattern(regexp = "^https?://.+") String evidenceUrl,
		@Size(max = 500) String note,
		@NotNull Instant observedAt) {
}
