package com.dessertpin.report;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Collections;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/area-requests")
@RequiredArgsConstructor
class PublicAreaRequestController {

	private final AreaRequestService service;

	/** 저장 여부가 드러나지 않도록 값의 형식이 맞으면 204다. authentication은 로그인하지 않았으면 null이다. */
	@PostMapping
	ResponseEntity<Void> request(@Valid @RequestBody AreaRequest request, Authentication authentication,
			@RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent,
			HttpServletRequest servletRequest) {
		// 헤더가 여러 줄이면 뒤에 덧붙인 줄까지 봐야 마지막 값을 알 수 있다.
		String forwardedFor = String.join(",", Collections.list(servletRequest.getHeaders("X-Forwarded-For")));
		service.record(request, authentication != null, userAgent,
				ClientAddress.resolve(servletRequest.getRemoteAddr(), forwardedFor));
		return ResponseEntity.noContent().build();
	}
}
