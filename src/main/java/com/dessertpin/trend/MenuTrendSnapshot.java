package com.dessertpin.trend;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 메뉴·출처별 최신 검색 추이 결과 1건. */
@Entity
@Table(name = "menu_trend_snapshots")
@IdClass(MenuTrendSnapshot.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuTrendSnapshot {

	public record Key(Integer menuId, String source) implements Serializable {
	}

	@Id
	@Column(name = "menu_id")
	private Integer menuId;

	@Id
	private String source;

	@Column(name = "fetched_at", nullable = false)
	private Instant fetchedAt;

	@Column(name = "start_date")
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Column(name = "recent_avg", nullable = false)
	private double recentAvg;

	@Column(name = "baseline_avg", nullable = false)
	private double baselineAvg;

	@Column(name = "rise_ratio")
	private Double riseRatio;

	@Column(name = "is_rising", nullable = false)
	private boolean rising;

	/** 마지막으로 자동 신호를 남긴 관측 시각. 갱신해도 지우지 않고, 신호가 삭제돼도 남는다. */
	@Column(name = "last_signal_observed_at")
	private Instant lastSignalObservedAt;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "weekly_averages", nullable = false, columnDefinition = "double precision[]")
	private List<Double> weeklyAverages;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false, columnDefinition = "text[]")
	private List<String> keywords;

	public static MenuTrendSnapshot of(Integer menuId, String source) {
		MenuTrendSnapshot s = new MenuTrendSnapshot();
		s.menuId = menuId;
		s.source = source;
		return s;
	}

	public void markSignalRecorded(Instant observedAt) {
		this.lastSignalObservedAt = observedAt;
	}

	public void update(Instant fetchedAt, TrendEvaluation e, List<String> keywords) {
		this.fetchedAt = fetchedAt;
		this.startDate = e.start();
		this.endDate = e.end();
		this.recentAvg = e.recentAvg();
		this.baselineAvg = e.baselineAvg();
		this.riseRatio = e.riseRatio();
		this.rising = e.rising();
		this.weeklyAverages = e.weeklyAverages();
		this.keywords = List.copyOf(keywords);
	}
}
