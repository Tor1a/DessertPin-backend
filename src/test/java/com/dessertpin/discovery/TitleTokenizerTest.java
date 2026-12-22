package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TitleTokenizerTest {

	@Test
	void 태그와_엔티티와_제외어를_걸러_단어를_뽑는다() {
		assertThat(TitleTokenizer.tokens("<b>딸기머랭롤</b> 후기 &amp; 성수 카페"))
			.contains("딸기머랭롤", "성수")
			.doesNotContain("후기", "카페", "amp");
	}

	@Test
	void 네_글자_이상이면_끝의_조사_하나를_뗀다() {
		assertThat(TitleTokenizer.tokens("머랭롤을 먹었다")).contains("머랭롤");
		assertThat(TitleTokenizer.tokens("소금빵을")).contains("소금빵");
	}

	@Test
	void 세_글자_이하는_조사를_떼지_않는다() {
		assertThat(TitleTokenizer.tokens("젤리 츄로 맛집"))
			.contains("젤리", "츄로")
			.doesNotContain("맛집");
	}

	@Test
	void 같은_단어는_한_번만_나온다() {
		assertThat(TitleTokenizer.tokens("머랭롤 머랭롤 머랭롤")).hasSize(1);
	}

	@Test
	void 한글이_없으면_빈_집합이다() {
		assertThat(TitleTokenizer.tokens("ABC cake 123")).isEmpty();
	}

	@Test
	void 조사를_뗀_결과가_제외어면_버린다() {
		assertThat(TitleTokenizer.tokens("크리스마스를")).isEmpty();
	}

	@Test
	void 제목을_정리한다() {
		assertThat(TitleTokenizer.cleanTitle("<b>머랭롤</b> &quot;후기&quot;  ")).isEqualTo("머랭롤 \"후기\"");
	}
}
