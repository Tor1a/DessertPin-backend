package com.dessertpin.recheck;

import com.dessertpin.recheck.dto.BlogRecheckRunResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/blog-recheck")
@RequiredArgsConstructor
public class AdminBlogRecheckController {

	private static final String NO_STORE = "private, no-store";

	private final BlogRecheckRunner runner;
	private final BlogRecheckService service;
	private final BlogRecheckRunRepository runs;

	@PostMapping("/run")
	ResponseEntity<Void> run() {
		if (service.dailyLimit() <= 0) {
			throw new BlogRecheckDisabledException();
		}
		if (!runner.start()) {
			throw new BlogRecheckAlreadyRunningException();
		}
		return ResponseEntity.accepted().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}

	@GetMapping("/runs/latest")
	ResponseEntity<BlogRecheckRunResponse> latest() {
		// 실행 중 여부를 먼저 읽는다. 뒤에 읽으면 "끝나지 않은 기록인데 실행 중 아님"이 나올 수 있다.
		boolean running = runner.isRunning();
		return runs.latest()
				.map(run -> ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
						.body(BlogRecheckRunResponse.of(run, service.dailyLimit(), running)))
				.orElseGet(() -> ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build());
	}
}
