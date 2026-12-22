package com.dessertpin.discovery;

import com.dessertpin.discovery.dto.DiscoveryListResponse;
import com.dessertpin.discovery.dto.MergeDiscoveryRequest;
import com.dessertpin.discovery.dto.RegisterDiscoveryRequest;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/discoveries")
@RequiredArgsConstructor
public class AdminDiscoveryController {

	private static final String NO_STORE = "private, no-store";

	private final DiscoveryQueryService query;
	private final DiscoveryDecisionService decisions;
	private final DiscoveryRunner runner;

	@GetMapping
	ResponseEntity<DiscoveryListResponse> list() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(query.list());
	}

	@PostMapping("/run")
	ResponseEntity<Void> run() {
		if (!runner.start()) {
			throw new DiscoveryAlreadyRunningException();
		}
		return ResponseEntity.accepted().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}

	@PostMapping("/{id}/register")
	ResponseEntity<Map<String, Integer>> register(@PathVariable Long id,
			@Valid @RequestBody RegisterDiscoveryRequest request) {
		Integer menuId = decisions.register(id, request.name(), request.slug());
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(Map.of("menuId", menuId));
	}

	@PostMapping("/{id}/merge")
	ResponseEntity<Map<String, Integer>> merge(@PathVariable Long id,
			@Valid @RequestBody MergeDiscoveryRequest request) {
		Integer menuId = decisions.merge(id, request.menuId());
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(Map.of("menuId", menuId));
	}

	@PostMapping("/{id}/dismiss")
	ResponseEntity<Void> dismiss(@PathVariable Long id) {
		decisions.dismiss(id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
