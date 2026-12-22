package com.dessertpin.trend;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dessertpin.trend.naver")
public record NaverTrendProperties(String baseUrl, String clientId, String clientSecret) {

	@Override
	public String toString() {
		return "NaverTrendProperties[baseUrl=" + baseUrl + ", clientId=***, clientSecret=***]";
	}
}
