package com.dessertpin.menu.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 메뉴가 어디서 발견됐는지. 이 메뉴로 처리한 검색어와 블로그 발견 단어다. */
public record MenuOrigins(List<Search> searches, List<Discovery> discoveries) {

	public record Search(String query, String action, Instant decidedAt, int searchesAtDecision) {
	}

	public record Discovery(String term, String decision, LocalDate firstSeenDate, int postCount) {
	}
}
