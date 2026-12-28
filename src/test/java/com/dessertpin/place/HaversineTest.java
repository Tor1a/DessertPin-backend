package com.dessertpin.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class HaversineTest {

	@Test
	void 같은_점의_거리는_0이다() {
		assertThat(Haversine.meters(37.5665, 126.9780, 37.5665, 126.9780)).isZero();
	}

	@Test
	void 서울과_부산은_약_325km다() {
		assertThat(Haversine.meters(37.5665, 126.9780, 35.1796, 129.0756)).isCloseTo(325_000, within(2_000.0));
	}

	@Test
	void 두_점의_순서를_바꿔도_거리가_같다() {
		assertThat(Haversine.meters(35.1796, 129.0756, 37.5665, 126.9780))
				.isCloseTo(Haversine.meters(37.5665, 126.9780, 35.1796, 129.0756), within(0.001));
	}
}
