package com.dessertpin.search.decision;

import java.time.Instant;

public record SearchDecisionResponse(String query, SearchDecisionAction action, Integer menuId, String menuName,
		int searchesAtDecision, Instant decidedAt) {
}
