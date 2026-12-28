package com.dessertpin.place.dto;

import com.dessertpin.menu.chain.ChainMatchType;
import java.time.LocalDate;

/** productName은 상품명 없이 넣은 예전 기록에서만 null이다. */
public record ChainNote(String brandName, String sourceUrl, LocalDate checkedOn, String productName,
		ChainMatchType matchType) {
}
