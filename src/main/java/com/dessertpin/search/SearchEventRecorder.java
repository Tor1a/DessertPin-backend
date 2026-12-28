package com.dessertpin.search;

import com.dessertpin.common.HourlyCap;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
class SearchEventRecorder {

	static final int MAX_EVENTS_PER_HOUR = 2000;

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final HourlyCap cap = new HourlyCap(MAX_EVENTS_PER_HOUR);

	SearchEventRecorder(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** 기록은 검색의 부가 작업이라 실패해도 검색은 성공한다. 검색어는 로그에 남기지 않는다. */
	void record(String queryNormalized, int resultCount, Integer menuId) {
		Instant now = Instant.now(clock);
		if (!cap.tryAcquire(now)) {
			return;
		}
		try {
			jdbc.update("""
					insert into search_events(query_normalized, result_count, menu_id, created_at)
					values (?, ?, ?, ?)
					""", queryNormalized, resultCount, menuId, now.atOffset(ZoneOffset.UTC));
		} catch (Exception e) {
			log.warn("검색 기록 실패: cause={}", e.getClass().getSimpleName());
		}
	}
}
