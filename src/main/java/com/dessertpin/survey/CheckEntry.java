package com.dessertpin.survey;

import java.time.Instant;

public record CheckEntry(Integer menuId, CheckResult result, SourceType sourceType,
		String sourceUrl, Instant sourcePublishedAt, PurchaseMode purchaseMode, String saleNote, Boolean newLaunch) {
}
