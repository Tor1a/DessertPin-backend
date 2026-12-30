package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class StoreMenuAutoStateTest {

	static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");

	static StoreMenu verifiedDaysAgo(int days) {
		Instant then = NOW.minus(Duration.ofDays(days));
		return StoreMenu.register(UUID.randomUUID(), 1, SourceType.VISIT, null, null, null, null,
				LocalDate.of(2026, 11, 1), then);
	}

	@Test
	void 자동_확인은_STALE을_풀고_true() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.hideStale(NOW.minus(Duration.ofDays(1)));
		Instant postedAt = NOW.minus(Duration.ofDays(3));

		assertThat(sm.autoVerify("https://blog.example/1", postedAt, NOW)).isTrue();

		assertThat(sm.getHiddenReason()).isNull();
		assertThat(sm.getHiddenAt()).isNull();
		assertThat(sm.getVerifiedBy()).isEqualTo(VerifiedBy.AUTO);
		assertThat(sm.getSourceType()).isEqualTo(SourceType.PUBLIC_POST);
		assertThat(sm.getSourceUrl()).isEqualTo("https://blog.example/1");
		assertThat(sm.getSourcePublishedAt()).isEqualTo(postedAt);
		assertThat(sm.getLastVerifiedAt()).isEqualTo(NOW);
		assertThat(sm.getAutoCheckedAt()).isEqualTo(NOW);
	}

	@Test
	void 자동_확인은_ADMIN을_풀지_않는다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.hideByAdmin(NOW);

		assertThat(sm.autoVerify("https://blog.example/1", NOW, NOW)).isFalse();

		assertThat(sm.getHiddenReason()).isEqualTo(HiddenReason.ADMIN);
	}

	@Test
	void 자동_확인은_미발견_횟수와_자동_숨김_시각을_지운다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.autoMiss(NOW);
		sm.autoMiss(NOW);

		sm.autoVerify("https://blog.example/1", NOW, NOW);

		assertThat(sm.getAutoMissCount()).isZero();
		assertThat(sm.getAutoHiddenAt()).isNull();
		assertThat(sm.isListed()).isTrue();
	}

	@Test
	void 한_번_미발견으로는_숨기지_않는다() {
		StoreMenu sm = verifiedDaysAgo(40);

		assertThat(sm.autoMiss(NOW)).isFalse();

		assertThat(sm.getHiddenReason()).isNull();
		assertThat(sm.getAutoMissCount()).isEqualTo(1);
		assertThat(sm.getAutoCheckedAt()).isEqualTo(NOW);
	}

	@Test
	void 두_번_미발견이고_30일_지나면_숨긴다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.autoMiss(NOW.minus(Duration.ofDays(1)));

		assertThat(sm.autoMiss(NOW)).isTrue();

		assertThat(sm.getHiddenReason()).isEqualTo(HiddenReason.STALE);
		assertThat(sm.getHiddenAt()).isEqualTo(NOW);
		assertThat(sm.getAutoHiddenAt()).isEqualTo(NOW);
	}

	@Test
	void 확인한_적이_없으면_두_번_미발견에_숨긴다() {
		// lastVerifiedAt이 null인 행은 SQL로만 생긴다.
		StoreMenu sm = verifiedDaysAgo(40);
		ReflectionTestUtils.setField(sm, "lastVerifiedAt", null);
		sm.autoMiss(NOW);

		assertThat(sm.autoMiss(NOW)).isTrue();
	}

	@Test
	void 정확히_30일이면_숨기지_않는다() {
		StoreMenu sm = verifiedDaysAgo(30);
		sm.autoMiss(NOW);

		assertThat(sm.autoMiss(NOW)).isFalse();
	}

	@Test
	void 확인_30일_안이면_미발견이어도_숨기지_않는다() {
		StoreMenu sm = verifiedDaysAgo(10);
		sm.autoMiss(NOW);
		sm.autoMiss(NOW);

		assertThat(sm.autoMiss(NOW)).isFalse();

		assertThat(sm.getHiddenReason()).isNull();
		assertThat(sm.getAutoMissCount()).isEqualTo(3);
	}

	@Test
	void 이미_내려간_기록은_다시_숨기지_않는다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.hideByAdmin(NOW);
		sm.autoMiss(NOW);

		assertThat(sm.autoMiss(NOW)).isFalse();

		assertThat(sm.getHiddenReason()).isEqualTo(HiddenReason.ADMIN);
		assertThat(sm.getAutoHiddenAt()).isNull();
	}

	@Test
	void 수동_확인은_자동_기록을_지운다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.autoMiss(NOW);
		sm.autoMiss(NOW);

		sm.markManual();
		sm.verify(NOW);

		assertThat(sm.getAutoMissCount()).isZero();
		assertThat(sm.getAutoHiddenAt()).isNull();
		assertThat(sm.getVerifiedBy()).isEqualTo(VerifiedBy.MANUAL);
		assertThat(sm.getHiddenReason()).isNull();
	}

	@Test
	void 다시_올리면_자동_숨김_시각을_지운다() {
		StoreMenu sm = verifiedDaysAgo(40);
		sm.autoMiss(NOW);
		sm.autoMiss(NOW);

		sm.unhide();

		assertThat(sm.getAutoHiddenAt()).isNull();
	}
}
