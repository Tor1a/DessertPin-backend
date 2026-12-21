package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TermNormalizerTest {

	@Test
	void 뒤_공백을_없앤다() {
		assertThat(TermNormalizer.normalize("두쫀쿠 ")).isEqualTo("두쫀쿠");
	}

	@Test
	void 모든_공백_문자를_없앤다() {
		assertThat(TermNormalizer.normalize(" 두 쫀\t쿠")).isEqualTo("두쫀쿠");
		assertThat(TermNormalizer.normalize("두 쫀　쿠")).isEqualTo("두쫀쿠");
	}

	@Test
	void 소문자로_바꾼다() {
		assertThat(TermNormalizer.normalize("DUBAI Cookie")).isEqualTo("dubaicookie");
	}

	@Test
	void 전각_문자는_반각으로_바꾼다() {
		assertThat(TermNormalizer.normalize("ＡＢＣ")).isEqualTo("abc");
	}

	@Test
	void 공백뿐이면_예외() {
		assertThatThrownBy(() -> TermNormalizer.normalize("   ")).isInstanceOf(IllegalArgumentException.class);
	}
}
