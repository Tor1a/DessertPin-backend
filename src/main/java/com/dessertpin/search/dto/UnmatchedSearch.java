package com.dessertpin.search.dto;

import java.time.Instant;
import java.util.List;

public record UnmatchedSearch(String query, long count, Instant lastSearchedAt,
		List<CandidateMatch> candidates) {
}
