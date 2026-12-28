package com.dessertpin.signal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

public final class PromotionRule {

	public static final int REQUIRED_TYPES = 2;

	private static final int REQUIRED_SOURCES = 2;

	/** 판정 순서: 관찰 시각, 종류(enum 선언 순서), id. 저장 전 신호(id 없음)는 맨 뒤. */
	private static final Comparator<MenuSignal> ORDER = Comparator.comparing(MenuSignal::getObservedAt)
		.thenComparing(MenuSignal::getSignalType)
		.thenComparing(MenuSignal::getId, Comparator.nullsLast(Comparator.naturalOrder()));

	private PromotionRule() {
	}

	/** expiresAt은 중복이면 null, duplicateOfId는 중복이 아니거나 원본이 저장 전이면 null. */
	public record Judged(MenuSignal signal, SignalStanding standing, Instant expiresAt, Long duplicateOfId) {
	}

	/** judged는 입력 순서, qualifiedTypes는 enum 선언 순서. */
	public record Evaluation(List<Judged> judged, List<SignalType> qualifiedTypes, boolean promotable) {
	}

	/** 그 종류를 인정하는 데 필요한 원본 신호 수. */
	public static int requiredCount(SignalType type) {
		return type.needsSourceKey() ? REQUIRED_SOURCES : 1;
	}

	/** 중복을 먼저 가리고 남은 원본에 유효기간을 적용한다. 중복은 원본이 만료돼도 그 자리를 이어받지 않는다.
	    SUPPLY·OBSERVATION은 인정 2건 이상(식별값 규칙상 출처가 모두 다르다), 수요는 1건 이상이면 그 종류를 인정한다. */
	public static Evaluation evaluate(Collection<MenuSignal> signals, Instant now) {
		List<MenuSignal> input = List.copyOf(signals);
		Judged[] judged = new Judged[input.size()];
		Map<String, MenuSignal> claimed = new HashMap<>();
		Map<SignalType, Integer> counted = new EnumMap<>(SignalType.class);
		for (int i : IntStream.range(0, input.size()).boxed()
				.sorted(Comparator.comparing(input::get, ORDER))
				.toList()) {
			MenuSignal s = input.get(i);
			Set<String> keys = EvidenceKeys.identities(s);
			Optional<MenuSignal> original = keys.stream().map(claimed::get).filter(Objects::nonNull).min(ORDER);
			if (original.isPresent()) {
				judged[i] = new Judged(s, SignalStanding.DUPLICATE, null, original.get().getId());
				continue;
			}
			keys.forEach(key -> claimed.put(key, s));
			Instant expiresAt = s.getObservedAt().plus(s.getSignalType().validity());
			SignalStanding standing = now.isBefore(expiresAt) ? SignalStanding.COUNTED : SignalStanding.EXPIRED;
			if (standing == SignalStanding.COUNTED) {
				counted.merge(s.getSignalType(), 1, Integer::sum);
			}
			judged[i] = new Judged(s, standing, expiresAt, null);
		}
		// EnumMap이라 enum 선언 순서로 나온다.
		List<SignalType> qualified = new ArrayList<>();
		counted.forEach((type, count) -> {
			if (count >= requiredCount(type)) {
				qualified.add(type);
			}
		});
		return new Evaluation(Collections.unmodifiableList(Arrays.asList(judged)), List.copyOf(qualified),
				qualified.size() >= REQUIRED_TYPES);
	}

	/** 후보와 식별값이 겹치는 기존 신호 중 판정 순서상 가장 앞선 것. 만료·중복 여부와 상관없이 모두 본다. */
	public static Optional<MenuSignal> findDuplicate(Collection<MenuSignal> existing, MenuSignal candidate) {
		Set<String> keys = EvidenceKeys.identities(candidate);
		return existing.stream()
			.filter(s -> !Collections.disjoint(EvidenceKeys.identities(s), keys))
			.min(ORDER);
	}
}
