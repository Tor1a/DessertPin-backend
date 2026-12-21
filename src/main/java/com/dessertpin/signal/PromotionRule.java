package com.dessertpin.signal;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PromotionRule {

	public static final int REQUIRED_TYPES = 2;

	private static final int REQUIRED_SOURCES = 2;

	private PromotionRule() {
	}

	/** 독립 근거로 인정되는 신호 종류. SUPPLY·OBSERVATION은 서로 다른 source_key가 2개 이상이어야 하고,
	    EXTERNAL_DEMAND·INTERNAL_DEMAND는 1건이면 된다. 결과는 enum 선언 순서. */
	public static List<SignalType> qualifiedTypes(Collection<MenuSignal> signals) {
		EnumSet<SignalType> present = EnumSet.noneOf(SignalType.class);
		EnumSet<SignalType> qualified = EnumSet.noneOf(SignalType.class);
		for (SignalType type : SignalType.values()) {
			Set<String> sources = new HashSet<>();
			for (MenuSignal s : signals) {
				if (s.getSignalType() != type) {
					continue;
				}
				present.add(type);
				if (s.getSourceKey() != null) {
					sources.add(s.getSourceKey());
				}
			}
			if (type.needsSourceKey() ? sources.size() >= REQUIRED_SOURCES : present.contains(type)) {
				qualified.add(type);
			}
		}
		return List.copyOf(qualified);
	}

	public static boolean promotable(Collection<MenuSignal> signals) {
		return qualifiedTypes(signals).size() >= REQUIRED_TYPES;
	}
}
