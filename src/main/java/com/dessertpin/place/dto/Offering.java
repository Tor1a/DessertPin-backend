package com.dessertpin.place.dto;

import com.dessertpin.survey.PurchaseMode;

public record Offering(String displayName, Integer price, PurchaseMode purchaseMode, String saleNote,
		String sourceUrl) {
}
