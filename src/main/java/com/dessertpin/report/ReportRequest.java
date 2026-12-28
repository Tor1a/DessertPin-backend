package com.dessertpin.report;

import com.dessertpin.survey.PurchaseMode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/** 형식 검사만 한다. 메뉴·매장·상권이 맞는지는 ReportService가 본다. */
public record ReportRequest(@NotNull UUID visitorId, @NotNull ReportKind kind, @NotBlank @Size(max = 100) String menuSlug,
		UUID storeId, @Size(max = 50) String storeName, @Size(max = 100) String areaSlug,
		@Size(max = 300) @Pattern(regexp = ReportRequest.LINK) String storeLink, LocalDate seenOn,
		@Size(max = 500) @Pattern(regexp = ReportRequest.LINK) String evidenceUrl, PurchaseMode purchaseMode,
		@Size(max = 200) String note) {

	/** 비었거나, 공백·제어 문자 없는 http(s) 주소. */
	static final String LINK = "^$|^(?i:https?)://[^\\s\\p{Cntrl}/?#][^\\s\\p{Cntrl}]*$";

	@AssertTrue
	boolean isWithoutNul() {
		return Stream.of(menuSlug, storeName, areaSlug, storeLink, evidenceUrl, note).filter(Objects::nonNull)
				.noneMatch(value -> value.indexOf('\0') >= 0);
	}
}
