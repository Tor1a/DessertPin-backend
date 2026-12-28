package com.dessertpin.signal;

import static com.dessertpin.signal.SignalStanding.COUNTED;
import static com.dessertpin.signal.SignalStanding.DUPLICATE;
import static com.dessertpin.signal.SignalStanding.EXPIRED;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PromotionRuleTest {

	static final Instant NOW = Instant.parse("2026-12-28T00:00:00Z");
	static final Instant AT = daysAgo(1);

	static Instant daysAgo(long days) {
		return NOW.minus(Duration.ofDays(days));
	}

	static MenuSignal signal(SignalType type, String sourceKey) {
		return signal(type, sourceKey, null, AT, null);
	}

	static MenuSignal signal(SignalType type, String sourceKey, String url, Instant observedAt, Long id) {
		MenuSignal s = MenuSignal.of(1, type, sourceKey, url, null, observedAt);
		ReflectionTestUtils.setField(s, "id", id);
		return s;
	}

	static PromotionRule.Evaluation evaluate(MenuSignal... signals) {
		return PromotionRule.evaluate(List.of(signals), NOW);
	}

	static List<SignalStanding> standings(MenuSignal... signals) {
		return evaluate(signals).judged().stream().map(PromotionRule.Judged::standing).toList();
	}

	@Test
	void 신호가_없으면_인정된_종류가_없다() {
		assertThat(evaluate().judged()).isEmpty();
		assertThat(evaluate().qualifiedTypes()).isEmpty();
		assertThat(evaluate().promotable()).isFalse();
	}

	@Test
	void 외부_수요는_한_건으로_인정된다() {
		assertThat(evaluate(signal(SignalType.EXTERNAL_DEMAND, null)).qualifiedTypes())
			.containsExactly(SignalType.EXTERNAL_DEMAND);
	}

	@Test
	void 공급은_서로_다른_출처_두_곳이어야_인정된다() {
		assertThat(evaluate(signal(SignalType.SUPPLY, "cafe.a"), signal(SignalType.SUPPLY, "cafe.b"))
			.qualifiedTypes()).containsExactly(SignalType.SUPPLY);
		assertThat(evaluate(signal(SignalType.SUPPLY, "cafe.a")).qualifiedTypes()).isEmpty();
	}

	@Test
	void 같은_출처의_공급_두_건은_인정되지_않는다() {
		assertThat(evaluate(signal(SignalType.SUPPLY, "post-1"), signal(SignalType.SUPPLY, "post-1"))
			.qualifiedTypes()).isEmpty();
		assertThat(evaluate(signal(SignalType.SUPPLY, "post-1"), signal(SignalType.SUPPLY, "post-1"),
				signal(SignalType.EXTERNAL_DEMAND, null)).promotable()).isFalse();
	}

	@Test
	void 직접_관찰도_서로_다른_출처_두_곳이어야_한다() {
		assertThat(evaluate(signal(SignalType.OBSERVATION, "a"), signal(SignalType.OBSERVATION, "a"))
			.qualifiedTypes()).isEmpty();
		assertThat(evaluate(signal(SignalType.OBSERVATION, "a"), signal(SignalType.OBSERVATION, "b"))
			.qualifiedTypes()).containsExactly(SignalType.OBSERVATION);
	}

	@Test
	void 종류가_두_가지면_승격할_수_있다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.INTERNAL_DEMAND, null),
				signal(SignalType.EXTERNAL_DEMAND, null));
		assertThat(result.qualifiedTypes())
			.containsExactly(SignalType.EXTERNAL_DEMAND, SignalType.INTERNAL_DEMAND);
		assertThat(result.promotable()).isTrue();
	}

	@Test
	void 한_종류만_여러_건이면_승격할_수_없다() {
		assertThat(evaluate(signal(SignalType.EXTERNAL_DEMAND, null, null, daysAgo(1), 1L),
				signal(SignalType.EXTERNAL_DEMAND, null, null, daysAgo(2), 2L),
				signal(SignalType.EXTERNAL_DEMAND, null, null, daysAgo(3), 3L)).promotable()).isFalse();
	}

	@Test
	void 같은_출처는_한_종류에만_인정된다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.OBSERVATION, "cafe.a"),
				signal(SignalType.OBSERVATION, "cafe.b"), signal(SignalType.SUPPLY, "cafe.a"),
				signal(SignalType.SUPPLY, "cafe.b"));
		assertThat(result.qualifiedTypes()).containsExactly(SignalType.SUPPLY);
		assertThat(result.promotable()).isFalse();
	}

	@Test
	void 공급은_60일이_되면_만료된다() {
		MenuSignal valid = signal(SignalType.SUPPLY, "a", null, daysAgo(59), 1L);
		MenuSignal expired = signal(SignalType.SUPPLY, "b", null, daysAgo(60), 2L);
		assertThat(standings(valid, expired)).containsExactly(COUNTED, EXPIRED);
		assertThat(evaluate(valid).judged().get(0).expiresAt())
			.isEqualTo(valid.getObservedAt().plus(Duration.ofDays(60)));
	}

	@Test
	void 수요와_관찰은_30일이_되면_만료된다() {
		for (SignalType type : new SignalType[] { SignalType.EXTERNAL_DEMAND, SignalType.INTERNAL_DEMAND,
				SignalType.OBSERVATION }) {
			assertThat(standings(signal(type, "a", null, daysAgo(29), 1L))).containsExactly(COUNTED);
			assertThat(standings(signal(type, "a", null, daysAgo(30), 1L))).containsExactly(EXPIRED);
		}
	}

	@Test
	void 만료된_신호를_빼면_승격할_수_없다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.SUPPLY, "a", null, daysAgo(61), 1L),
				signal(SignalType.SUPPLY, "b", null, daysAgo(61), 2L),
				signal(SignalType.EXTERNAL_DEMAND, null, null, NOW, 3L));
		assertThat(result.qualifiedTypes()).containsExactly(SignalType.EXTERNAL_DEMAND);
		assertThat(result.promotable()).isFalse();
	}

	@Test
	void 같은_매장의_공급은_가장_이른_것만_원본이다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.SUPPLY, "store:a", null, daysAgo(1), 1L),
				signal(SignalType.SUPPLY, "store:a", null, daysAgo(3), 2L),
				signal(SignalType.SUPPLY, "store:a", null, daysAgo(2), 3L));
		assertThat(result.judged()).extracting(PromotionRule.Judged::standing)
			.containsExactly(DUPLICATE, COUNTED, DUPLICATE);
		assertThat(result.judged()).extracting(PromotionRule.Judged::duplicateOfId).containsExactly(2L, null, 2L);
		assertThat(result.judged().get(0).expiresAt()).isNull();
		assertThat(result.qualifiedTypes()).isEmpty();
	}

	@Test
	void 원본이_만료돼도_중복이_자리를_이어받지_않는다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.SUPPLY, "store:a", null, daysAgo(70), 1L),
				signal(SignalType.SUPPLY, "store:a", null, daysAgo(1), 2L),
				signal(SignalType.SUPPLY, "store:b", null, daysAgo(1), 3L));
		assertThat(result.judged()).extracting(PromotionRule.Judged::standing)
			.containsExactly(EXPIRED, DUPLICATE, COUNTED);
		assertThat(result.qualifiedTypes()).isEmpty();
	}

	@Test
	void 같은_게시물을_다른_출처로_다시_인용하면_중복이다() {
		PromotionRule.Evaluation result = evaluate(
				signal(SignalType.SUPPLY, "store:a", "https://blog.naver.com/a/1", daysAgo(2), 1L),
				signal(SignalType.SUPPLY, "store:b", "https://m.blog.naver.com/a/1", daysAgo(1), 2L));
		assertThat(result.judged()).extracting(PromotionRule.Judged::standing).containsExactly(COUNTED, DUPLICATE);
		assertThat(result.qualifiedTypes()).isEmpty();
	}

	@Test
	void 중복_신호는_식별값을_차지하지_않는다() {
		assertThat(standings(signal(SignalType.SUPPLY, "a", "https://example.com/1", daysAgo(3), 1L),
				signal(SignalType.SUPPLY, "b", "https://example.com/1", daysAgo(2), 2L),
				signal(SignalType.SUPPLY, "b", "https://example.com/2", daysAgo(1), 3L)))
			.containsExactly(COUNTED, DUPLICATE, COUNTED);
	}

	@Test
	void 공급과_관찰_중_먼저_관찰된_쪽이_원본이다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.SUPPLY, "cafe.a", null, daysAgo(5), 1L),
				signal(SignalType.OBSERVATION, "cafe.a", null, daysAgo(10), 2L));
		assertThat(result.judged()).extracting(PromotionRule.Judged::standing).containsExactly(DUPLICATE, COUNTED);
		assertThat(result.judged().get(0).duplicateOfId()).isEqualTo(2L);
	}

	@Test
	void 같은_집계_기간의_수요는_하나만_원본이다() {
		Instant morning = Instant.parse("2026-12-20T15:00:00Z");
		Instant evening = Instant.parse("2026-12-21T14:59:00Z");
		Instant nextDay = Instant.parse("2026-12-21T15:00:00Z");
		assertThat(standings(signal(SignalType.EXTERNAL_DEMAND, "naver-datalab", null, morning, 1L),
				signal(SignalType.EXTERNAL_DEMAND, "naver-datalab", null, evening, 2L),
				signal(SignalType.EXTERNAL_DEMAND, "naver-datalab", null, nextDay, 3L)))
			.containsExactly(COUNTED, DUPLICATE, COUNTED);
		assertThat(standings(signal(SignalType.INTERNAL_DEMAND, null, null, morning, 1L),
				signal(SignalType.INTERNAL_DEMAND, null, null, evening, 2L)))
			.containsExactly(COUNTED, DUPLICATE);
	}

	@Test
	void 같은_시각이면_id가_작은_쪽이_원본이고_저장_전_신호는_맨_뒤다() {
		PromotionRule.Evaluation result = evaluate(signal(SignalType.SUPPLY, "a", null, AT, null),
				signal(SignalType.SUPPLY, "a", null, AT, 7L));
		assertThat(result.judged()).extracting(PromotionRule.Judged::standing).containsExactly(DUPLICATE, COUNTED);
		assertThat(result.judged().get(0).duplicateOfId()).isEqualTo(7L);
	}

	@Test
	void 판정_결과는_입력_순서를_지킨다() {
		MenuSignal newest = signal(SignalType.SUPPLY, "a", null, daysAgo(1), 1L);
		MenuSignal oldest = signal(SignalType.SUPPLY, "b", null, daysAgo(90), 2L);
		MenuSignal middle = signal(SignalType.EXTERNAL_DEMAND, null, null, daysAgo(10), 3L);
		assertThat(evaluate(newest, oldest, middle).judged()).extracting(PromotionRule.Judged::signal)
			.containsExactly(newest, oldest, middle);
	}

	@Test
	void 겹치는_기존_신호는_만료됐어도_찾는다() {
		MenuSignal old = signal(SignalType.SUPPLY, "store:a", null, daysAgo(90), 1L);
		MenuSignal later = signal(SignalType.SUPPLY, "store:a", null, daysAgo(1), 2L);
		MenuSignal candidate = signal(SignalType.OBSERVATION, "store:a", null, NOW, null);
		assertThat(PromotionRule.findDuplicate(List.of(later, old), candidate)).containsSame(old);
		assertThat(PromotionRule.findDuplicate(List.of(later, old),
				signal(SignalType.SUPPLY, "store:b", null, NOW, null))).isEmpty();
	}
}
