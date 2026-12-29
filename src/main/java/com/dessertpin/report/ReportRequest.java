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
		UUID storeId, @Size(max = 50) @Pattern(regexp = ReportRequest.TEXT) String storeName,
		@Size(max = 100) String areaSlug, @Size(max = 300) @Pattern(regexp = ReportRequest.LINK) String storeLink,
		LocalDate seenOn, @Size(max = 500) @Pattern(regexp = ReportRequest.LINK) String evidenceUrl,
		PurchaseMode purchaseMode, @Size(max = 200) @Pattern(regexp = ReportRequest.TEXT) String note,
		ChangeField changeField) {

	/** 제어 문자(NUL·줄바꿈 포함)와 방향 전환·폭 없는 문자(Cf)는 관리자 화면의 글자를 속일 수 있어 받지 않는다. */
	static final String TEXT = "[^\\p{Cc}\\p{Cf}]*";

	/** 비었거나, 유니코드 공백·제어·Cf 문자 없는 http(s) 주소. */
	static final String LINK = "^$|^(?i:https?)://[^\\p{Z}\\p{Cc}\\p{Cf}/?#][^\\p{Z}\\p{Cc}\\p{Cf}]*$";

	@AssertTrue
	boolean isSlugWithoutNul() {
		return Stream.of(menuSlug, areaSlug).filter(Objects::nonNull).noneMatch(value -> value.indexOf('\0') >= 0);
	}

	/** 달라진 항목은 정보 수정 제보에는 꼭 있고, 다른 종류에는 없어야 한다. */
	@AssertTrue
	boolean isChangeFieldOnlyForChange() {
		return (kind == ReportKind.CHANGE) == (changeField != null);
	}
}
