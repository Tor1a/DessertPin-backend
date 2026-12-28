package com.dessertpin.report;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
@RequestMapping("/api/public/reports")
@RequiredArgsConstructor
class PublicReportController {

	private final ReportService service;

	/** 저장 여부가 드러나지 않도록 값이 맞으면 204다. authentication은 로그인하지 않았으면 null이다. */
	@PostMapping
	ResponseEntity<Void> report(@Valid @RequestBody ReportRequest request, Authentication authentication,
			@RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent,
			@RequestHeader(name = "X-Forwarded-For", required = false) String forwardedFor,
			HttpServletRequest servletRequest) {
		service.record(request, authentication != null, userAgent,
				ClientAddress.resolve(servletRequest.getRemoteAddr(), forwardedFor));
		return ResponseEntity.noContent().build();
	}
}
