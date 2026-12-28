package com.dessertpin.survey.dto;

import com.dessertpin.survey.CheckEntry;
import com.dessertpin.survey.CheckResult;
import com.dessertpin.survey.PurchaseMode;
import com.dessertpin.survey.SourceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SubmitChecksRequest(@NotNull UUID sessionId,
		@NotEmpty @Size(max = 50) List<@NotNull @Valid Entry> entries) {

	public record Entry(@NotNull Integer menuId, @NotNull CheckResult result, SourceType sourceType,
			@Size(max = 2000) String sourceUrl, Instant sourcePublishedAt, PurchaseMode purchaseMode,
			@Size(max = 500) String saleNote, Boolean newLaunch) {

		CheckEntry toEntry() {
			return new CheckEntry(menuId, result, sourceType, sourceUrl, sourcePublishedAt, purchaseMode, saleNote,
					newLaunch);
		}
	}

	public List<CheckEntry> toEntries() {
		return entries.stream().map(Entry::toEntry).toList();
	}
}
