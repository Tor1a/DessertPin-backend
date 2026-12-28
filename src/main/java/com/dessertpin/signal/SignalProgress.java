package com.dessertpin.signal;

import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** 후보의 근거 현황. 승격 판정 결과를 종류별로 다시 세어 만들기 때문에 판정과 어긋나지 않는다. */
public record SignalProgress(List<TypeProgress> types, int typesNeeded, boolean promotable) {

	/** earliestExpiry는 인정 중인 신호가 없으면 null. */
	public record TypeProgress(SignalType type, int counted, int required, boolean qualified, Instant earliestExpiry) {
	}

	/** types는 enum 선언 순서로 모든 종류를 담는다. */
	public static SignalProgress of(PromotionRule.Evaluation e) {
		List<TypeProgress> types = Arrays.stream(SignalType.values()).map(type -> {
			List<Instant> expiries = e.judged().stream()
					.filter(j -> j.standing() == SignalStanding.COUNTED && j.signal().getSignalType() == type)
					.map(PromotionRule.Judged::expiresAt)
					.toList();
			return new TypeProgress(type, expiries.size(), PromotionRule.requiredCount(type),
					e.qualifiedTypes().contains(type), expiries.stream().min(Comparator.naturalOrder()).orElse(null));
		}).toList();
		return new SignalProgress(types, Math.max(0, PromotionRule.REQUIRED_TYPES - e.qualifiedTypes().size()),
				e.promotable());
	}

	/** 인정 중인 모든 신호 중 가장 빠른 만료 시각. 인정 중인 신호가 없으면 null. */
	public Instant earliestExpiry() {
		return types.stream().map(TypeProgress::earliestExpiry).filter(Objects::nonNull)
				.min(Comparator.naturalOrder()).orElse(null);
	}

	/** 한 종류만 인정됐고, 출처가 더 필요한 종류(공급·관찰) 중 하나가 출처 한 곳만 남겨 둔 상태. */
	public boolean nearPromotion() {
		return typesNeeded == PromotionRule.REQUIRED_TYPES - 1 && types.stream()
				.anyMatch(t -> t.type().needsSourceKey() && !t.qualified() && t.counted() == t.required() - 1);
	}
}
