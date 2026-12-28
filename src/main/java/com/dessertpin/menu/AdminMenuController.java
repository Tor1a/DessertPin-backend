package com.dessertpin.menu;

import com.dessertpin.menu.dto.AdminMenuDetailResponse;
import com.dessertpin.menu.dto.AdminMenuResponse;
import com.dessertpin.menu.dto.ChangeStatusRequest;
import com.dessertpin.menu.dto.CreateMenuRequest;
import com.dessertpin.menu.dto.StatusReasonRequest;
import com.dessertpin.menu.dto.UpdateMenuRequest;
import com.dessertpin.signal.SignalProgress;
import com.dessertpin.survey.CoverageService;
import com.dessertpin.survey.dto.CoverageResponse;
import com.dessertpin.trend.TrendService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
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
@RequestMapping("/api/admin/menus")
@RequiredArgsConstructor
public class AdminMenuController {

	private static final String NO_STORE = "private, no-store";

	private final MenuService service;
	private final TrendService trendService;
	private final CoverageService coverageService;

	@GetMapping
	ResponseEntity<List<AdminMenuResponse>> list() {
		List<Menu> menus = service.findAll();
		Map<Integer, SignalProgress> progress = service.candidateProgress(menus);
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(menus.stream().map(m -> AdminMenuResponse.from(m, progress.get(m.getId()))).toList());
	}

	@GetMapping("/{id}")
	ResponseEntity<AdminMenuDetailResponse> detail(@PathVariable Integer id) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(service.detail(id).withTrend(trendService.latest(id).orElse(null)));
	}

	@GetMapping("/{id}/coverage")
	ResponseEntity<CoverageResponse> coverage(@PathVariable Integer id) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(coverageService.coverage(id));
	}

	@PostMapping
	ResponseEntity<AdminMenuResponse> create(@Valid @RequestBody CreateMenuRequest request) {
		Menu menu = service.create(request.name(), request.slug());
		return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(AdminMenuResponse.from(menu));
	}

	@PatchMapping("/{id}/status")
	ResponseEntity<AdminMenuResponse> changeStatus(@PathVariable Integer id,
			@Valid @RequestBody ChangeStatusRequest request) {
		Menu menu = service.changeStatus(id, request.status(), request.publicReason());
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(AdminMenuResponse.from(menu));
	}

	@PatchMapping("/{id}/status-reason")
	ResponseEntity<AdminMenuResponse> changeStatusReason(@PathVariable Integer id,
			@Valid @RequestBody StatusReasonRequest request) {
		Menu menu = service.changeStatusReason(id, request.publicReason());
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(AdminMenuResponse.from(menu));
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@PathVariable Integer id) {
		service.delete(id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}

	@PatchMapping("/{id}")
	ResponseEntity<AdminMenuResponse> update(@PathVariable Integer id, @Valid @RequestBody UpdateMenuRequest request) {
		Menu menu = service.update(id, request);
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(AdminMenuResponse.from(menu));
	}
}
