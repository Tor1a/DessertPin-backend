package com.dessertpin.dashboard;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 관리자 홈의 오늘 할 일. */
public record DashboardResponse(Survey survey, List<PromotableMenu> promotable, Discoveries discoveries,
		Searches searches) {

	public record Survey(int unchecked, int overdue, List<DueStore> top) {
	}

	/** lastCheckedAt과 dueAt은 미조사 매장이면 null. */
	public record DueStore(UUID storeId, String name, Instant lastCheckedAt, Instant dueAt) {
	}

	public record PromotableMenu(Integer id, String name) {
	}

	public record Discoveries(int pending) {
	}

	public record Searches(int unmatched, int withCandidates) {
	}
}
