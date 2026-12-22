package com.dessertpin.trend;

import com.dessertpin.trend.dto.TrendResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/menus/{id}/trend")
@RequiredArgsConstructor
public class AdminMenuTrendController {

	private final TrendService service;

	@PostMapping("/refresh")
	ResponseEntity<TrendResponse> refresh(@PathVariable Integer id) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(service.refresh(id));
	}
}
