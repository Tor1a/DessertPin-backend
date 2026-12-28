package com.dessertpin.place;

import com.dessertpin.survey.PurchaseMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 공개 대상 store_menus 한 줄. 매장 단위로 묶기 전 상태다.
record OfferingRow(UUID storeId, String storeName, String address, double lat, double lng, String instagramHandle,
		String orderUrl,
		String displayName, Integer price, PurchaseMode purchaseMode, String saleNote, String sourceUrl,
		LocalDate firstSeenOn, Instant lastVerifiedAt, Instant publishedAt) {
}
