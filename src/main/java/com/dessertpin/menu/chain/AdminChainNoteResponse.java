package com.dessertpin.menu.chain;

import java.time.LocalDate;

/** productName은 상품명 없이 넣은 예전 기록에서만 null이다. */
public record AdminChainNoteResponse(long id, String brandName, String productName, ChainMatchType matchType,
		LocalDate checkedOn, String sourceUrl) {
}
