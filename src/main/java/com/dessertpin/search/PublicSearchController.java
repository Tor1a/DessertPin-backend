package com.dessertpin.search;

import com.dessertpin.search.dto.SearchResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/search")
@RequiredArgsConstructor
public class PublicSearchController {

	private final SearchService service;

	@GetMapping
	ResponseEntity<SearchResponse> search(@RequestParam(defaultValue = "") String q) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(service.search(q));
	}
}
