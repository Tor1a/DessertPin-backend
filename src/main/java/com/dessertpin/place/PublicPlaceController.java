package com.dessertpin.place;

import com.dessertpin.place.dto.MenuPlacesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicPlaceController {

	private final PlaceService service;

	@GetMapping("/menus/{slug}/places")
	MenuPlacesResponse menuPlaces(@PathVariable String slug) {
		return service.menuPlaces(slug);
	}
}
