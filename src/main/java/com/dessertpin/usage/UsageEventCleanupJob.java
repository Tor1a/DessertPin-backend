package com.dessertpin.usage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 보관 기간이 지난 이용 기록을 하루 한 번 지운다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class UsageEventCleanupJob {

	private static final Duration RETENTION = Duration.ofDays(395);

	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
	public void cleanUp() {
		int deleted = jdbc.update("delete from usage_events where created_at < ?",
				Instant.now(clock).minus(RETENTION).atOffset(ZoneOffset.UTC));
		log.info("이용 기록 정리: {}건 삭제", deleted);
	}
}
