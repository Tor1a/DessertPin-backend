package com.dessertpin.menu;

import com.dessertpin.menu.dto.PublicMenuResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/menus")
@RequiredArgsConstructor
public class PublicMenuController {

	private final MenuService service;

	@GetMapping
	List<PublicMenuResponse> list() {
		return service.findPublicListed().stream().map(PublicMenuResponse::from).toList();
	}

	@GetMapping("/{slug}")
	PublicMenuResponse get(@PathVariable String slug) {
		return service.findPublicBySlug(slug).map(PublicMenuResponse::from)
				.orElseThrow(() -> new MenuNotFoundException(slug));
	}
}
