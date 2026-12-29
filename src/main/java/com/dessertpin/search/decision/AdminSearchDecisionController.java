package com.dessertpin.search.decision;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/searches/decisions")
@RequiredArgsConstructor
public class AdminSearchDecisionController {

	private static final String NO_STORE = "private, no-store";

	private final SearchDecisionService service;

	@PostMapping
	ResponseEntity<SearchDecisionResponse> decide(@Valid @RequestBody SearchDecisionRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.decide(request));
	}

	@GetMapping
	ResponseEntity<List<SearchDecisionResponse>> recent() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(service.recent());
	}

	@DeleteMapping
	ResponseEntity<Void> undo(@RequestParam String query) {
		service.undo(query);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
