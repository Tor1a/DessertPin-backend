package com.dessertpin.recheck.dto;

import com.dessertpin.recheck.BlogRecheckRun;
import java.time.Instant;

public record BlogRecheckRunResponse(Instant startedAt, Instant finishedAt, int attempted, int verified, int hidden,
		int revived, int searches, int dailyLimit, boolean quotaHit, String error, boolean running) {

	public static BlogRecheckRunResponse of(BlogRecheckRun run, int dailyLimit, boolean running) {
		return new BlogRecheckRunResponse(run.startedAt(), run.finishedAt(), run.attempted(), run.verified(),
				run.hidden(), run.revived(), run.searches(), dailyLimit, run.quotaHit(), run.error(), running);
	}
}
