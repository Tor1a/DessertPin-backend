package com.dessertpin.search.dto;

import java.time.Instant;

public record UnmatchedSearch(String query, long count, Instant lastSearchedAt) {
}
