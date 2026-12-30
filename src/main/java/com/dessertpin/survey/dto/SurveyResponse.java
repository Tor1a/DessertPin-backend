package com.dessertpin.survey.dto;

import com.dessertpin.survey.CheckResult;
import com.dessertpin.survey.HiddenReason;
import com.dessertpin.survey.PurchaseMode;
import com.dessertpin.survey.TodoReason;
import com.dessertpin.survey.VerifiedBy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 조사 표: 열(메뉴) x 행(매장). 메뉴 id를 문자열 키로 쓰는 results는 조사한 적 있는 메뉴만 담는다. */
public record SurveyResponse(List<MenuColumn> menus, List<StoreRow> stores, SurveyCounts counts) {

	public record MenuColumn(int id, String name, String status) {
	}

	/** todoReasons는 할 일이 아니면 빈 목록. */
	public record StoreRow(UUID id, String name, String instagramHandle, String checkTier, Instant lastCheckedAt,
			Instant lastPartialCheckedAt, Instant dueAt, Map<String, LatestCheck> results, List<Listing> listings,
			List<Recheck> rechecks, List<TodoReason> todoReasons) {
	}

	public record Recheck(int menuId, String menuName, String kind, Instant requestedAt) {
	}

	public record LatestCheck(CheckResult result, Instant checkedAt) {
	}

	/** verifiedBy는 마지막 확인 출처(사람 조사 MANUAL, 블로그 자동 확인 AUTO). 기록 전이면 null. */
	public record Listing(UUID storeMenuId, int menuId, boolean active, HiddenReason hiddenReason,
			Instant lastVerifiedAt, PurchaseMode purchaseMode, String saleNote, VerifiedBy verifiedBy) {
	}
}
