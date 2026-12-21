package com.dessertpin.signal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PromotionRuleTest {

	static final Instant AT = Instant.parse("2026-12-01T00:00:00Z");

	static MenuSignal signal(SignalType type, String sourceKey) {
		return MenuSignal.of(1, type, sourceKey, null, null, AT);
	}

	@Test
	void 신호가_없으면_인정된_종류가_없다() {
		assertThat(PromotionRule.qualifiedTypes(List.of())).isEmpty();
		assertThat(PromotionRule.promotable(List.of())).isFalse();
	}

	@Test
	void 외부_수요는_한_건으로_인정된다() {
		assertThat(PromotionRule.qualifiedTypes(List.of(signal(SignalType.EXTERNAL_DEMAND, null))))
			.containsExactly(SignalType.EXTERNAL_DEMAND);
	}

	@Test
	void 공급은_서로_다른_출처_두_곳이어야_인정된다() {
		assertThat(PromotionRule.qualifiedTypes(List.of(signal(SignalType.SUPPLY, "cafe.a"),
				signal(SignalType.SUPPLY, "cafe.b")))).containsExactly(SignalType.SUPPLY);
		assertThat(PromotionRule.qualifiedTypes(List.of(signal(SignalType.SUPPLY, "cafe.a")))).isEmpty();
	}

	@Test
	void 같은_출처의_공급_두_건은_인정되지_않는다() {
		List<MenuSignal> signals = List.of(signal(SignalType.SUPPLY, "post-1"), signal(SignalType.SUPPLY, "post-1"));
		assertThat(PromotionRule.qualifiedTypes(signals)).isEmpty();
		assertThat(PromotionRule.promotable(List.of(signal(SignalType.SUPPLY, "post-1"),
				signal(SignalType.SUPPLY, "post-1"), signal(SignalType.EXTERNAL_DEMAND, null)))).isFalse();
	}

	@Test
	void 직접_관찰도_서로_다른_출처_두_곳이어야_한다() {
		assertThat(PromotionRule.qualifiedTypes(List.of(signal(SignalType.OBSERVATION, "a"),
				signal(SignalType.OBSERVATION, "a")))).isEmpty();
		assertThat(PromotionRule.qualifiedTypes(List.of(signal(SignalType.OBSERVATION, "a"),
				signal(SignalType.OBSERVATION, "b")))).containsExactly(SignalType.OBSERVATION);
	}

	@Test
	void 종류가_두_가지면_승격할_수_있다() {
		List<MenuSignal> signals = List.of(signal(SignalType.INTERNAL_DEMAND, null),
				signal(SignalType.EXTERNAL_DEMAND, null));
		assertThat(PromotionRule.qualifiedTypes(signals))
			.containsExactly(SignalType.EXTERNAL_DEMAND, SignalType.INTERNAL_DEMAND);
		assertThat(PromotionRule.promotable(signals)).isTrue();
	}

	@Test
	void 한_종류만_여러_건이면_승격할_수_없다() {
		List<MenuSignal> signals = List.of(signal(SignalType.EXTERNAL_DEMAND, null),
				signal(SignalType.EXTERNAL_DEMAND, null), signal(SignalType.EXTERNAL_DEMAND, null));
		assertThat(PromotionRule.promotable(signals)).isFalse();
	}

	@Test
	void 같은_출처는_한_종류에만_인정된다() {
		List<MenuSignal> signals = List.of(signal(SignalType.SUPPLY, "cafe.a"), signal(SignalType.SUPPLY, "cafe.b"),
				signal(SignalType.OBSERVATION, "cafe.a"), signal(SignalType.OBSERVATION, "cafe.b"));
		assertThat(PromotionRule.qualifiedTypes(signals)).containsExactly(SignalType.SUPPLY);
		assertThat(PromotionRule.promotable(signals)).isFalse();
	}
}
