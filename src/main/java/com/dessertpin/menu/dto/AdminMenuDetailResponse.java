package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.menu.MenuTerm;
import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.signal.SignalType;
import com.dessertpin.signal.dto.SignalResponse;
import java.time.Instant;
import java.util.List;

public record AdminMenuDetailResponse(Integer id, String slug, String name, MenuStatus status, Instant detectedAt,
		Instant trendingAt, Instant firstSignalAt, List<TermResponse> terms, List<SignalResponse> signals,
		List<SignalType> qualifiedSignalTypes, boolean promotable) {

	/** signals는 observedAt 내림차순으로 넘긴다. */
	public static AdminMenuDetailResponse of(Menu m, List<MenuTerm> terms, List<MenuSignal> signals) {
		return new AdminMenuDetailResponse(m.getId(), m.getSlug(), m.getName(), m.getStatus(), m.getDetectedAt(),
				m.getTrendingAt(), m.getFirstSignalAt(), terms.stream().map(TermResponse::from).toList(),
				signals.stream().map(SignalResponse::from).toList(), PromotionRule.qualifiedTypes(signals),
				PromotionRule.promotable(signals));
	}
}
