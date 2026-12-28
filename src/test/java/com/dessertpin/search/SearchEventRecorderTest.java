package com.dessertpin.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(OutputCaptureExtension.class)
class SearchEventRecorderTest {

	private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
	private final Clock clock = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);

	@Test
	void 저장에_실패해도_예외를_던지지_않고_검색어_없이_로그를_남긴다(CapturedOutput output) {
		when(jdbc.update(anyString(), any(Object[].class)))
				.thenThrow(new DataAccessResourceFailureException("비밀검색어"));
		SearchEventRecorder recorder = new SearchEventRecorder(jdbc, clock);

		assertThatCode(() -> recorder.record("비밀검색어", 0, null)).doesNotThrowAnyException();

		assertThat(output).contains("검색 기록 실패: cause=DataAccessResourceFailureException")
				.doesNotContain("비밀검색어");
	}

	@Test
	void 한_시간에_2000건을_넘으면_저장하지_않는다() {
		SearchEventRecorder recorder = new SearchEventRecorder(jdbc, clock);

		for (int i = 0; i < SearchEventRecorder.MAX_EVENTS_PER_HOUR + 1; i++) {
			recorder.record("소금빵", 0, null);
		}

		assertThat(mockingDetails(jdbc).getInvocations()).hasSize(2000);
	}
}
