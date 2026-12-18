package com.dessertpin.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AdminPropertiesTest {

	@Test
	void toString에_비밀번호_해시가_나오지_않는다() {
		String text = new AdminProperties("admin", "$2y$10$secretHashValue").toString();
		assertThat(text).doesNotContain("secretHashValue").contains("admin").contains("***");
	}
}
