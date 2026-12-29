package com.dessertpin.place;

import com.dessertpin.place.dto.AreaMenuResponse;
import com.dessertpin.place.dto.AreaRef;
import com.dessertpin.place.dto.HomeResponse;
import com.dessertpin.place.dto.MenuPlacesResponse;
import com.dessertpin.place.dto.StoreRef;
import java.util.List;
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

	@GetMapping("/home")
	HomeResponse home() {
		return service.home();
	}

	@GetMapping("/areas")
	List<AreaRef> areas() {
		return service.areas();
	}

	@GetMapping("/areas/{areaSlug}/stores")
	List<StoreRef> areaStores(@PathVariable String areaSlug) {
		return service.areaStores(areaSlug);
	}

	@GetMapping("/menus/{slug}/places")
	MenuPlacesResponse menuPlaces(@PathVariable String slug) {
		return service.menuPlaces(slug);
	}

	@GetMapping("/areas/{areaSlug}/menus/{menuSlug}")
	AreaMenuResponse areaMenu(@PathVariable String areaSlug, @PathVariable String menuSlug) {
		return service.areaMenu(areaSlug, menuSlug);
	}
}
