package com.dessertpin.report.dto;

import com.dessertpin.report.ChangeField;
import com.dessertpin.report.ReportKind;
import com.dessertpin.survey.PurchaseMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** 같은 대상을 가리키며 함께 대기 중이거나 함께 처리된 제보. reporters는 서로 다른 방문자 수다. */
public record ReportGroup(String key, ReportKind kind, int menuId, String menuName, UUID storeId, String storeName,
		Integer areaId, String areaName, int reporters, int count, Instant firstAt, Instant lastAt, String status,
		Instant decidedAt, String decisionReason, UUID linkedStoreId, List<Item> items) {

	public record Item(long id, LocalDate seenOn, String evidenceUrl, String storeLink, PurchaseMode purchaseMode,
			String note, Instant createdAt, ChangeField changeField) {
	}
}
