package com.dessertpin.search;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class UnmatchedSearchApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		clock.reset();
		clock.set(NOW);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private void searched(String query, int resultCount, Duration ago) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) values (?, ?, ?)",
				query, resultCount, NOW.minus(ago).atOffset(ZoneOffset.UTC));
	}

	private ResultActions unmatched() throws Exception {
		AdminLogin admin = AdminLogin.login(mvc);
		return mvc.perform(admin.auth(get("/api/admin/searches/unmatched"))).andExpect(status().isOk());
	}

	@Test
	void 최근_30일의_결과_0건_검색어를_많이_찾은_순으로_준다() throws Exception {
		IntStream.rangeClosed(1, 3).forEach(h -> searched("머랭쿠키", 0, Duration.ofHours(h)));
		IntStream.rangeClosed(1, 5).forEach(h -> searched("소금빵", 0, Duration.ofDays(h)));
		IntStream.rangeClosed(1, 4).forEach(h -> searched("두쫀쿠", 1, Duration.ofHours(h)));
		searched("머랭", 2, Duration.ofHours(1));
		searched("옛날검색", 0, Duration.ofDays(40));

		unmatched()
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].query").value("소금빵"))
				.andExpect(jsonPath("$[0].count").value(5))
				.andExpect(jsonPath("$[0].lastSearchedAt").value("2026-12-21T03:00:00Z"))
				.andExpect(jsonPath("$[1].query").value("머랭쿠키"))
				.andExpect(jsonPath("$[1].count").value(3))
				.andExpect(jsonPath("$[1].lastSearchedAt").value("2026-12-22T02:00:00Z"));
	}

	@Test
	void 검색어는_100개까지_준다() throws Exception {
		IntStream.rangeClosed(1, 101).forEach(i -> searched("검색" + i, 0, Duration.ofMinutes(i)));

		unmatched().andExpect(jsonPath("$.length()").value(100));
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mvc.perform(get("/api/admin/searches/unmatched")).andExpect(status().isUnauthorized());
	}
}
