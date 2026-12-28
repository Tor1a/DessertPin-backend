package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.menu.MenuTerm;
import com.dessertpin.menu.chain.AdminChainNoteResponse;
import com.dessertpin.menu.photo.MenuPhotoService.PhotoView;
import com.dessertpin.signal.MenuSignal;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.signal.SignalProgress;
import com.dessertpin.signal.SignalType;
import com.dessertpin.signal.dto.SignalResponse;
import com.dessertpin.trend.dto.TrendResponse;
import java.time.Instant;
import java.util.List;

public record AdminMenuDetailResponse(Integer id, String slug, String name, MenuStatus status, String statusReason,
		Instant detectedAt,
		Instant trendingAt, Instant firstSignalAt, String description, List<String> ingredients, List<String> textures,
		PhotoView photo, List<TermResponse> terms, List<SignalResponse> signals,
		List<SignalType> qualifiedSignalTypes, boolean promotable, TrendResponse trend, List<AdminChainNoteResponse> chainNotes,
		SignalProgress progress, MenuOrigins origins) {

	/** signals는 observedAt 내림차순으로 넘긴다. now는 신호의 유효기간을 재는 기준 시각. */
	public static AdminMenuDetailResponse of(Menu m, List<MenuTerm> terms, List<MenuSignal> signals,
			String statusReason, PhotoView photo,
			List<AdminChainNoteResponse> chainNotes, MenuOrigins origins, Instant now) {
		PromotionRule.Evaluation evaluation = PromotionRule.evaluate(signals, now);
		return new AdminMenuDetailResponse(m.getId(), m.getSlug(), m.getName(), m.getStatus(), statusReason,
				m.getDetectedAt(),
				m.getTrendingAt(), m.getFirstSignalAt(), m.getDescription(), m.getIngredients(), m.getTextures(),
				photo, terms.stream().map(TermResponse::from).toList(),
				evaluation.judged().stream().map(SignalResponse::from).toList(), evaluation.qualifiedTypes(),
				evaluation.promotable(), null, chainNotes,
				m.getStatus() == MenuStatus.CANDIDATE ? SignalProgress.of(evaluation) : null, origins);
	}

	/** 검색 추이를 붙인 사본. 조회한 적이 없으면 null. */
	public AdminMenuDetailResponse withTrend(TrendResponse trend) {
		return new AdminMenuDetailResponse(id, slug, name, status, statusReason, detectedAt, trendingAt, firstSignalAt,
				description, ingredients, textures, photo, terms, signals, qualifiedSignalTypes, promotable, trend,
				chainNotes, progress, origins);
	}
}
