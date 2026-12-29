package com.dessertpin.usage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 보관 기간이 지난 이용 기록과 동네 조사 요청을 하루 한 번 지운다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class UsageEventCleanupJob {

	private static final Duration RETENTION = Duration.ofDays(395);

	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
	public void cleanUp() {
		OffsetDateTime cutoff = Instant.now(clock).minus(RETENTION).atOffset(ZoneOffset.UTC);
		int events = jdbc.update("delete from usage_events where created_at < ?", cutoff);
		int requests = jdbc.update("delete from area_requests where created_at < ?", cutoff);
		log.info("보관 기간 정리: 이용 기록 {}건, 동네 조사 요청 {}건 삭제", events, requests);
	}
}
