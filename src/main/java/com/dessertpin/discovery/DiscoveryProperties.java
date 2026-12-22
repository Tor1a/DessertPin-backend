package com.dessertpin.discovery;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dessertpin.discovery")
public record DiscoveryProperties(boolean scheduleEnabled, int minPosts, int maxClassifyPerRun,
		int pagesPerQuery, List<String> queries, Ollama ollama) {

	public record Ollama(String baseUrl, String model) {
	}
}
