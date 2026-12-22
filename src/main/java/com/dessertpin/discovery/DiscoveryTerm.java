package com.dessertpin.discovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 블로그 제목에서 발견한 후보 단어 1개와 그 분류·운영자 결정. */
@Entity
@Table(name = "discovery_terms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DiscoveryTerm {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true)
	private String term;

	@Column(name = "first_seen_date", nullable = false)
	private LocalDate firstSeenDate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Classification classification = Classification.UNCLASSIFIED;

	@Column(name = "classified_at")
	private Instant classifiedAt;

	private String classifier;

	@Column(name = "classify_attempts", nullable = false)
	private int classifyAttempts;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Decision decision = Decision.PENDING;

	@Column(name = "decided_at")
	private Instant decidedAt;

	@Column(name = "menu_id")
	private Integer menuId;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "example_titles", nullable = false, columnDefinition = "text[]")
	private List<String> exampleTitles = new ArrayList<>();

	public static DiscoveryTerm of(String term, LocalDate firstSeenDate) {
		DiscoveryTerm t = new DiscoveryTerm();
		t.term = term;
		t.firstSeenDate = firstSeenDate;
		return t;
	}

	/** 운영자 결정을 남긴다. 이미 결정된 후보에는 다시 결정할 수 없다. */
	public void decide(Decision d, Integer menuId, Instant now) {
		if (decision != Decision.PENDING) {
			throw new IllegalStateException("이미 결정된 후보입니다.");
		}
		this.decision = d;
		this.menuId = menuId;
		this.decidedAt = now;
	}
}
