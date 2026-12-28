package com.dessertpin.search;

import com.dessertpin.search.dto.UnmatchedSearch;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/searches")
@RequiredArgsConstructor
public class AdminSearchController {

	private final SearchService service;

	@GetMapping("/unmatched")
	ResponseEntity<List<UnmatchedSearch>> unmatched() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(service.unmatched());
	}
}
