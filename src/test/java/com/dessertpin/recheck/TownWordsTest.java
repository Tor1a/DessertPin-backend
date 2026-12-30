package com.dessertpin.recheck;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TownWordsTest {

	@Test
	void 도로명_주소에서_시군구와_도로명을_뽑는다() {
		assertThat(TownWords.of("경기 부천시 원미구 길주로 105", List.of("부천 신중동")))
			.containsExactlyInAnyOrder("부천시", "부천", "원미구", "원미", "길주", "신중동", "신중");
	}

	@Test
	void 동읍면은_그_낱말과_접미사_뗀_형태를_쓴다() {
		assertThat(TownWords.of("충남 홍성군 홍북읍 신경리 1", List.of()))
			.containsExactlyInAnyOrder("홍성군", "홍성", "홍북읍", "홍북");
	}

	@Test
	void 접미사를_떼면_한_글자인_형태는_버린다() {
		assertThat(TownWords.of("서울 중구 을지로 12", List.of()))
			.containsExactlyInAnyOrder("중구", "을지");
	}

	@Test
	void 번길은_숫자와_번길을_뗀다() {
		assertThat(TownWords.of("부일로205번길 12", List.of()))
			.containsExactly("부일로", "부일");
	}

	@Test
	void 괄호_낱말과_숫자로_시작하는_낱말은_무시한다() {
		assertThat(TownWords.of("원미구, 105번길 3 (중동, 위브 상가동)", List.of()))
			.containsExactlyInAnyOrder("원미구", "원미");
	}

	@Test
	void 주소가_없으면_상권_낱말만_쓴다() {
		assertThat(TownWords.of(null, List.of("Seongsu 연무장길")))
			.containsExactlyInAnyOrder("seongsu", "연무장길", "연무장");
	}
}
