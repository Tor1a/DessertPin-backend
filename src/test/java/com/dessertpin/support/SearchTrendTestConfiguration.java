package com.dessertpin.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class SearchTrendTestConfiguration {

	@Bean
	@Primary
	StubSearchTrendSource stubSearchTrendSource() {
		return new StubSearchTrendSource();
	}
}
