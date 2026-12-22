package com.dessertpin.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class DiscoveryTestConfiguration {

	@Bean
	@Primary
	StubBlogTitleSource stubBlogTitleSource() {
		return new StubBlogTitleSource();
	}

	@Bean
	@Primary
	StubTermClassifier stubTermClassifier() {
		return new StubTermClassifier();
	}
}
