package com.dessertpin.place;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RegionsTest {

	@Test
	void 주소의_첫_단어를_짧은_지역_이름으로_바꾼다() {
		assertThat(Regions.of("서울특별시 성동구 아차산로 135")).isEqualTo("서울");
		assertThat(Regions.of("경기도 성남시 분당구 판교역로 1")).isEqualTo("경기");
		assertThat(Regions.of("인천광역시 연수구 송도동")).isEqualTo("인천");
		assertThat(Regions.of("전북특별자치도 전주시")).isEqualTo("전북");
		assertThat(Regions.of("충청남도 천안시")).isEqualTo("충남");
	}

	@Test
	void 줄임말과_앞뒤_공백도_알아본다() {
		assertThat(Regions.of("  서울 마포구 연남동")).isEqualTo("서울");
		assertThat(Regions.of("경기 수원시")).isEqualTo("경기");
	}

	@Test
	void 알_수_없는_주소는_기타다() {
		assertThat(Regions.of("성동구 아차산로")).isEqualTo("기타");
		assertThat(Regions.of("")).isEqualTo("기타");
		assertThat(Regions.of(null)).isEqualTo("기타");
	}
}
