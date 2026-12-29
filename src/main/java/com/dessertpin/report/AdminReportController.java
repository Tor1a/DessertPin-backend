package com.dessertpin.report;

import com.dessertpin.report.dto.AdminReportsResponse;
import com.dessertpin.report.dto.ReportDecisionRequest;
import com.dessertpin.report.dto.ReportGroup;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reports")
@RequiredArgsConstructor
public class AdminReportController {

	private static final String NO_STORE = "private, no-store";

	private final ReportQueryService query;
	private final ReportDecisionService decisions;

	@GetMapping
	ResponseEntity<AdminReportsResponse> list() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(query.list());
	}

	@PostMapping("/decision")
	ResponseEntity<ReportGroup> decide(@Valid @RequestBody ReportDecisionRequest request) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(decisions.decide(request));
	}
}
