package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.store.CheckTier;
import com.dessertpin.store.Store;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SurveyDueTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");

	private static Store store(CheckTier tier, Instant lastCheckedAt) {
		Store store = Store.create("가게", "주소", 37.5, 126.8, null, null, Set.of());
		store.changeCheckTier(tier);
		if (lastCheckedAt != null) {
			store.markChecked(lastCheckedAt);
		}
		return store;
	}

	@Test
	void 미조사_매장은_기한이_없고_기한_지남이다() {
		Store store = store(CheckTier.WEEKLY, null);
		assertThat(SurveyDue.dueAt(store)).isNull();
		assertThat(SurveyDue.isDue(store, NOW)).isTrue();
	}

	@Test
	void 기한이_정확히_지금이면_기한_지남이다() {
		Store store = store(CheckTier.WEEKLY, NOW.minus(Duration.ofDays(7)));
		assertThat(SurveyDue.dueAt(store)).isEqualTo(NOW);
		assertThat(SurveyDue.isDue(store, NOW)).isTrue();
	}

	@Test
	void 기한이_1초_남았으면_지나지_않았다() {
		Store store = store(CheckTier.WEEKLY, NOW.minus(Duration.ofDays(7)).plusSeconds(1));
		assertThat(SurveyDue.isDue(store, NOW)).isFalse();
	}

	@Test
	void 잦은_조사_매장은_60시간이_경계다() {
		assertThat(SurveyDue.isDue(store(CheckTier.FREQUENT, NOW.minus(Duration.ofHours(60))), NOW)).isTrue();
		assertThat(SurveyDue.isDue(store(CheckTier.FREQUENT, NOW.minus(Duration.ofHours(60)).plusSeconds(1)), NOW))
				.isFalse();
	}
}
