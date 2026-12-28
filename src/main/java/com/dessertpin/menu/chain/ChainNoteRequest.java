package com.dessertpin.menu.chain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** 브랜드와 상품명은 앞뒤 공백을 지운 값으로 검사하고 저장한다. 확인일의 미래 여부는 서비스가 본다. */
public record ChainNoteRequest(@NotBlank @Size(max = 40) String brandName,
		@NotBlank @Size(max = 60) String productName, @NotNull ChainMatchType matchType,
		@NotNull LocalDate checkedOn,
		@NotNull @Size(max = 2000) @Pattern(regexp = "^https?://\\S+$") String sourceUrl) {

	public ChainNoteRequest {
		brandName = brandName == null ? null : brandName.strip();
		productName = productName == null ? null : productName.strip();
	}
}
