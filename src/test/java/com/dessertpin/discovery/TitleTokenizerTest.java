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
	void 조사는_떼지_않는다() {
		assertThat(TitleTokenizer.tokens("머랭롤을 먹었다")).contains("머랭롤을").doesNotContain("머랭롤");
		assertThat(TitleTokenizer.tokens("소금빵을")).containsExactly("소금빵을");
	}

	@Test
	void 조사와_같은_글자로_끝나는_메뉴_이름은_그대로_둔다() {
		assertThat(TitleTokenizer.tokens("휘낭시에 애플파이 젤리 츄로 맛집"))
			.containsExactly("휘낭시에", "애플파이", "젤리", "츄로");
	}

	@Test
	void 열한_글자_이상_덩어리는_통째로_버린다() {
		assertThat(TitleTokenizer.tokens("가나다라마바사아자차카타")).isEmpty();
		assertThat(TitleTokenizer.tokens("가나다라마바사아자차 머랭롤")).containsExactly("가나다라마바사아자차", "머랭롤");
		assertThat(TitleTokenizer.tokens("가나다라마바사아자차카")).isEmpty();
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
	void 제목을_정리한다() {
		assertThat(TitleTokenizer.cleanTitle("<b>머랭롤</b> &quot;후기&quot;  ")).isEqualTo("머랭롤 \"후기\"");
	}
}
