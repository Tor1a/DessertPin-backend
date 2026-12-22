package com.dessertpin.discovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 발견 실행 1회의 결과 기록. 상태 값: 수집 OK/SKIPPED/RATE_LIMITED/AUTH_FAILED/FAILED, 분류 OK/SKIPPED/FAILED. */
@Entity
@Table(name = "discovery_runs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DiscoveryRun {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Column(name = "posts_fetched", nullable = false)
	private int postsFetched;

	@Column(name = "new_posts", nullable = false)
	private int newPosts;

	@Column(name = "terms_classified", nullable = false)
	private int termsClassified;

	@Column(name = "collect_status", nullable = false)
	private String collectStatus;

	@Column(name = "classify_status", nullable = false)
	private String classifyStatus;

	public static DiscoveryRun of(Instant startedAt, Instant finishedAt, int postsFetched, int newPosts,
			int termsClassified, String collectStatus, String classifyStatus) {
		DiscoveryRun r = new DiscoveryRun();
		r.startedAt = startedAt;
		r.finishedAt = finishedAt;
		r.postsFetched = postsFetched;
		r.newPosts = newPosts;
		r.termsClassified = termsClassified;
		r.collectStatus = collectStatus;
		r.classifyStatus = classifyStatus;
		return r;
	}
}
