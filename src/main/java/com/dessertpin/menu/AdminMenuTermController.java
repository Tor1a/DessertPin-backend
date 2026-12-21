package com.dessertpin.menu;

import com.dessertpin.menu.dto.CreateTermRequest;
import com.dessertpin.menu.dto.TermResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/menus/{menuId}/terms")
@RequiredArgsConstructor
public class AdminMenuTermController {

	private static final String NO_STORE = "private, no-store";

	private final MenuTermService service;

	@GetMapping
	ResponseEntity<List<TermResponse>> list(@PathVariable Integer menuId) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.list(menuId).stream().map(TermResponse::from).toList());
	}

	@PostMapping
	ResponseEntity<TermResponse> add(@PathVariable Integer menuId, @Valid @RequestBody CreateTermRequest request) {
		MenuTerm term = service.add(menuId, request.term(), request.relation());
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(TermResponse.from(term));
	}

	@DeleteMapping("/{termId}")
	ResponseEntity<Void> remove(@PathVariable Integer menuId, @PathVariable Long termId) {
		service.remove(menuId, termId);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
