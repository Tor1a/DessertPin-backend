package com.dessertpin.search.dto;

import java.util.List;

/** query는 정규화한 검색어다. 조건에 맞지 않는 검색어면 null. */
public record SearchResponse(String query, List<SearchResult> results) {
}
