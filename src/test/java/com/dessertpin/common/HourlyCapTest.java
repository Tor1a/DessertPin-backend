package com.dessertpin.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class HourlyCapTest {

	private final HourlyCap cap = new HourlyCap(3);

	private boolean at(String time) {
		return cap.tryAcquire(Instant.parse("2026-12-22T" + time + "Z"));
	}

	@Test
	void 같은_시간대에는_한도까지만_허용한다() {
		assertThat(at("10:00:00")).isTrue();
		assertThat(at("10:15:00")).isTrue();
		assertThat(at("10:30:00")).isTrue();
		assertThat(at("10:59:59")).isFalse();
		assertThat(at("11:00:00")).isTrue();
	}

	@Test
	void 시간대가_바뀌면_다시_센다() {
		assertThat(at("10:59:59")).isTrue();
		assertThat(at("10:59:59")).isTrue();
		assertThat(at("10:59:59")).isTrue();
		assertThat(at("10:59:59")).isFalse();
		assertThat(at("11:00:00")).isTrue();
		assertThat(at("11:00:00")).isTrue();
		assertThat(at("11:00:00")).isTrue();
		assertThat(at("11:00:00")).isFalse();
	}

	@Test
	void 한_시간_넘게_건너뛰어도_새로_센다() {
		at("10:00:00");
		at("10:00:00");
		at("10:00:00");
		assertThat(at("15:30:00")).isTrue();
	}
}
