package com.dessertpin.area;

import com.dessertpin.area.dto.AreaResponse;
import com.dessertpin.area.dto.CreateAreaRequest;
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
@RequestMapping("/api/admin/areas")
@RequiredArgsConstructor
public class AdminAreaController {

	private static final String NO_STORE = "private, no-store";

	private final AreaService service;

	@GetMapping
	ResponseEntity<List<AreaResponse>> list() {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(service.findAll().stream().map(AreaResponse::from).toList());
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@PathVariable Integer id) {
		service.delete(id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}

	@PostMapping
	ResponseEntity<AreaResponse> create(@Valid @RequestBody CreateAreaRequest request) {
		Area area = service.create(request.slug(), request.name(), request.centerLat(), request.centerLng());
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(AreaResponse.from(area));
	}
}
