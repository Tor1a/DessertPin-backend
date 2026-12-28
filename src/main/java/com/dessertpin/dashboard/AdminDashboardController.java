package com.dessertpin.dashboard;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

	private final DashboardService service;

	@GetMapping
	ResponseEntity<DashboardResponse> dashboard() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(service.dashboard());
	}
}
