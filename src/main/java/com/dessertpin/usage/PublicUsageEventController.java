package com.dessertpin.usage;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/public/events")
@RequiredArgsConstructor
class PublicUsageEventController {

	private final UsageEventService service;

	/** 저장 여부가 드러나지 않도록 형식이 맞으면 언제나 204다. authentication은 로그인하지 않았으면 null이다. */
	@PostMapping
	ResponseEntity<Void> record(@Valid @RequestBody UsageEventRequest request, Authentication authentication,
			@RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent) {
		try {
			service.record(request, authentication != null, userAgent);
		}
		catch (RuntimeException e) { // 값이 섞일 수 있어 메시지는 남기지 않는다.
			log.warn("이용 기록 실패: cause={}", e.getClass().getSimpleName());
		}
		return ResponseEntity.noContent().build();
	}
}
