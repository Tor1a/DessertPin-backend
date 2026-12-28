package com.dessertpin.menu.chain;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 목록은 관리자 메뉴 상세 응답의 chainNotes로 준다. */
@RestController
@RequestMapping("/api/admin/menus/{menuId}/chain-notes")
@RequiredArgsConstructor
public class AdminChainNoteController {

	private static final String NO_STORE = "private, no-store";

	private final ChainNoteService service;

	@PostMapping
	ResponseEntity<AdminChainNoteResponse> add(@PathVariable Integer menuId,
			@Valid @RequestBody ChainNoteRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.add(menuId, request));
	}

	@PutMapping("/{id}")
	ResponseEntity<AdminChainNoteResponse> update(@PathVariable Integer menuId, @PathVariable Long id,
			@Valid @RequestBody ChainNoteRequest request) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.update(menuId, id, request));
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> remove(@PathVariable Integer menuId, @PathVariable Long id) {
		service.remove(menuId, id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
