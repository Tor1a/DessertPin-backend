package com.dessertpin.signal;

import com.dessertpin.signal.dto.CreateSignalRequest;
import com.dessertpin.signal.dto.SignalResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/menus/{menuId}/signals")
@RequiredArgsConstructor
public class AdminMenuSignalController {

	private static final String NO_STORE = "private, no-store";

	private final MenuSignalService service;

	@PostMapping
	ResponseEntity<SignalResponse> add(@PathVariable Integer menuId, @Valid @RequestBody CreateSignalRequest request) {
		MenuSignal signal = service.add(menuId, request);
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(SignalResponse.from(signal));
	}

	@DeleteMapping("/{signalId}")
	ResponseEntity<Void> remove(@PathVariable Integer menuId, @PathVariable Long signalId) {
		service.remove(menuId, signalId);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
