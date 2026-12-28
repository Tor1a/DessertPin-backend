package com.dessertpin.usage;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class UsageEventCleanupTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");

	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired UsageEventCleanupJob job;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.set(NOW);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	@Test
	void deletesOnlyRowsOlderThan395Days() {
		int menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		UUID old = insert(menu, 396);
		UUID kept = insert(menu, 394);

		job.cleanUp();

		assertThat(jdbc.queryForList("select visitor_id from usage_events", UUID.class))
				.containsExactly(kept).doesNotContain(old);
	}

	private UUID insert(int menuId, int daysAgo) {
		UUID visitor = UUID.randomUUID();
		jdbc.update("insert into usage_events(visitor_id, event_type, menu_id, created_at) values (?, 'MENU_VIEW', ?, ?)",
				visitor, menuId, NOW.minus(Duration.ofDays(daysAgo)).atOffset(ZoneOffset.UTC));
		return visitor;
	}
}
