package com.dessertpin.dashboard;

import com.dessertpin.recheck.dto.BlogRecheckRunResponse;
import com.dessertpin.signal.SignalProgress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 관리자 홈의 오늘 할 일. blogRecheck는 블로그 자동 재확인의 마지막 실행이고, 실행 기록이 없으면 null. */
public record DashboardResponse(Survey survey, List<PromotableMenu> promotable, Discoveries discoveries,
		Searches searches, NoStoreViews noStoreViews, List<NearPromotion> nearPromotion,
		List<RisingUnsurveyed> risingUnsurveyed, Rechecks rechecks, Reports reports,
		BlogRecheckRunResponse blogRecheck) {

	/** todo는 할 일 매장 수, top은 할 일 매장 상위(조사 화면 할 일 보기와 같은 순서). */
	public record Survey(int todo, int unchecked, int overdue, List<DueStore> top) {
	}

	/** lastCheckedAt과 dueAt은 미조사 매장이면 null. */
	public record DueStore(UUID storeId, String name, Instant lastCheckedAt, Instant dueAt) {
	}

	public record PromotableMenu(Integer id, String name) {
	}

	/** earliestExpiry는 인정 중인 신호 중 가장 빠른 만료 시각. */
	public record NearPromotion(Integer id, String name, SignalProgress progress, Instant earliestExpiry) {
	}

	/** riseRatio는 기준 검색량이 0이면 null. */
	public record RisingUnsurveyed(Integer id, String name, Double riseRatio, Instant fetchedAt) {
	}

	public record Discoveries(int pending) {
	}

	/** count는 남은 (매장, 메뉴) 재확인 수, top은 오래된 순. */
	public record Rechecks(int count, List<Recheck> top) {
	}

	public record Recheck(UUID storeId, String storeName, String menuName, String kind, Instant requestedAt) {
	}

	/** pending은 검수를 기다리는 제보 묶음 수. */
	public record Reports(int pending) {
	}

	public record Searches(int unmatched, int withCandidates) {
	}

	/** views·visitors는 최근 7일 조회, requesters는 최근 30일 요청 방문자 수. recordingSince는 이용 기록이 하나도 없으면 null. */
	public record NoStoreViews(Instant recordingSince, List<NoStoreView> top) {
	}

	public record NoStoreView(String areaSlug, String areaName, String menuSlug, String menuName, int views,
			int visitors, int requesters) {
	}
}
