package com.dessertpin.search.decision;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 결과 없는 검색어 하나의 처리 기록. 행은 {@link SearchDecisionRepository#claim}으로만 만든다. */
@Entity
@Table(name = "search_query_decisions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SearchDecision {

	@Id
	@Column(name = "query_normalized")
	private String queryNormalized;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private SearchDecisionAction action;

	@Column(name = "menu_id")
	private Integer menuId;

	@Column(name = "searches_at_decision", nullable = false)
	private int searchesAtDecision;

	@Column(name = "decided_at", nullable = false)
	private Instant decidedAt;
}
