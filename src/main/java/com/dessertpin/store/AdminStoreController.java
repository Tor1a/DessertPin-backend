package com.dessertpin.store;

import com.dessertpin.store.dto.AdminStoreResponse;
import com.dessertpin.store.dto.CreateStoreRequest;
import com.dessertpin.store.dto.UpdateStoreRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/stores")
@RequiredArgsConstructor
public class AdminStoreController {

	private static final String NO_STORE = "private, no-store";

	private final StoreService service;

	@GetMapping
	ResponseEntity<List<AdminStoreResponse>> list() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.findAll().stream().map(AdminStoreResponse::from).toList());
	}

	@PostMapping
	ResponseEntity<AdminStoreResponse> create(@Valid @RequestBody CreateStoreRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(AdminStoreResponse.from(service.create(request)));
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@PathVariable UUID id) {
		service.delete(id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}

	@PatchMapping("/{id}")
	ResponseEntity<AdminStoreResponse> update(@PathVariable UUID id, @Valid @RequestBody UpdateStoreRequest request) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(AdminStoreResponse.from(service.update(id, request)));
	}
}
