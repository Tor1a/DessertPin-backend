package com.dessertpin.recheck;

import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class BlogRecheckRunnerTest {

	@Test
	void 하루_상한이_음수면_예약_실행을_하지_않는다() {
		BlogRecheckService service = mock(BlogRecheckService.class);
		when(service.dailyLimit()).thenReturn(-1);
		BlogRecheckRunner runner = new BlogRecheckRunner(service, new BlogRecheckProperties(-1, 0, true));

		runner.scheduled();

		verify(service, after(300).never()).runOnce();
		runner.shutdown();
	}
}
