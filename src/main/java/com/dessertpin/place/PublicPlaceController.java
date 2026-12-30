package com.dessertpin.place;

import com.dessertpin.place.dto.AreaMenuResponse;
import com.dessertpin.place.dto.HomeResponse;
import com.dessertpin.place.dto.MenuPlacesResponse;
import com.dessertpin.place.dto.PublicArea;
import com.dessertpin.place.dto.StoreRef;
import com.dessertpin.place.dto.UpdatesResponse;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

	@GetMapping("/updates")
	ResponseEntity<UpdatesResponse> updates(@RequestParam(required = false) String areas,
			@RequestParam(required = false) String menus, @RequestParam(required = false) Instant since) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(service.updates(areas, menus, since));
	}

	@GetMapping("/areas")
	List<PublicArea> areas() {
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
