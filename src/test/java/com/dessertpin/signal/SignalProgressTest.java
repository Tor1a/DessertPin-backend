package com.dessertpin.signal;

import static com.dessertpin.signal.PromotionRuleTest.NOW;
import static com.dessertpin.signal.PromotionRuleTest.daysAgo;
import static com.dessertpin.signal.PromotionRuleTest.signal;
import static com.dessertpin.signal.SignalType.EXTERNAL_DEMAND;
import static com.dessertpin.signal.SignalType.INTERNAL_DEMAND;
import static com.dessertpin.signal.SignalType.OBSERVATION;
import static com.dessertpin.signal.SignalType.SUPPLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class SignalProgressTest {

	private static SignalProgress progress(MenuSignal... signals) {
		return SignalProgress.of(PromotionRule.evaluate(List.of(signals), NOW));
	}

	@Test
	void 신호가_없어도_네_종류를_선언_순서로_낸다() {
		SignalProgress p = progress();

		assertThat(p.types())
			.extracting(SignalProgress.TypeProgress::type, SignalProgress.TypeProgress::counted,
					SignalProgress.TypeProgress::required, SignalProgress.TypeProgress::qualified,
					SignalProgress.TypeProgress::earliestExpiry)
			.containsExactly(tuple(SUPPLY, 0, 2, false, null), tuple(EXTERNAL_DEMAND, 0, 1, false, null),
					tuple(INTERNAL_DEMAND, 0, 1, false, null), tuple(OBSERVATION, 0, 2, false, null));
		assertThat(p.typesNeeded()).isEqualTo(2);
		assertThat(p.promotable()).isFalse();
	}

	@Test
	void 중복과_만료는_세지_않는다() {
		SignalProgress p = progress(
				signal(SUPPLY, "cafe.a", null, daysAgo(1), 1L),
				signal(SUPPLY, "cafe.a", null, daysAgo(1), 2L),
				signal(SUPPLY, "cafe.b", null, daysAgo(16), 3L),
				signal(EXTERNAL_DEMAND, null, null, daysAgo(8), 4L));

		assertThat(p.types().get(0).counted()).isEqualTo(1);
		assertThat(p.types().get(0).qualified()).isFalse();
		assertThat(p.types().get(1).counted()).isZero();
		assertThat(p.types().get(1).earliestExpiry()).isNull();
		assertThat(p.typesNeeded()).isEqualTo(2);
	}

	@Test
	void 만료_시각은_인정_중인_신호_중_가장_빠른_것() {
		SignalProgress p = progress(
				signal(SUPPLY, "cafe.a", null, daysAgo(3), 1L),
				signal(SUPPLY, "cafe.b", null, daysAgo(10), 2L),
				signal(SUPPLY, "cafe.c", null, daysAgo(20), 3L));

		assertThat(p.types().get(0).counted()).isEqualTo(2);
		assertThat(p.types().get(0).qualified()).isTrue();
		assertThat(p.types().get(0).earliestExpiry()).isEqualTo(daysAgo(10).plus(Duration.ofDays(15)));
		assertThat(p.typesNeeded()).isEqualTo(1);
		assertThat(p.promotable()).isFalse();
	}

	@Test
	void 승격_가능_여부는_승격_규칙과_같다() {
		List<MenuSignal> signals = List.of(signal(EXTERNAL_DEMAND, null), signal(INTERNAL_DEMAND, null),
				signal(OBSERVATION, "a"));
		PromotionRule.Evaluation evaluation = PromotionRule.evaluate(signals, NOW);
		SignalProgress p = SignalProgress.of(evaluation);

		assertThat(p.promotable()).isTrue().isEqualTo(evaluation.promotable());
		assertThat(p.typesNeeded()).isZero();
		assertThat(p.types().stream().filter(SignalProgress.TypeProgress::qualified).map(SignalProgress.TypeProgress::type))
			.containsExactlyElementsOf(evaluation.qualifiedTypes());
	}

	@Test
	void 인정_종류가_셋_이상이어도_모자란_종류_수는_0() {
		SignalProgress p = progress(signal(EXTERNAL_DEMAND, null), signal(INTERNAL_DEMAND, null),
				signal(SUPPLY, "a"), signal(SUPPLY, "b"));

		assertThat(p.typesNeeded()).isZero();
	}
}
