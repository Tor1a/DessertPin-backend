package com.dessertpin.discovery.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DiscoveryListResponse(boolean running, int minPosts, LastRun lastRun, List<Item> items) {

	public record LastRun(Instant startedAt, Instant finishedAt, int postsFetched, int newPosts,
			int termsClassified, String collectStatus, String classifyStatus) {
	}

	public record Item(long id, String term, int recentPosts, int previousPosts, LocalDate firstSeenDate,
			List<String> exampleTitles) {
	}
}
