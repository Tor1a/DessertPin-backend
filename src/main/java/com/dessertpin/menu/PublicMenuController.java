package com.dessertpin.menu;

import com.dessertpin.menu.dto.PublicMenuDetailResponse;
import com.dessertpin.menu.dto.PublicMenuResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/menus")
@RequiredArgsConstructor
public class PublicMenuController {

	private final MenuService service;
	private final MenuEvidenceService evidenceService;

	@GetMapping
	List<PublicMenuResponse> list(@RequestParam(required = false) String status) {
		return service.findPublicListed(parseStatus(status)).stream().map(PublicMenuResponse::from).toList();
	}

	/** 값이 없으면 전체. 값이 있으면 정확한 대문자 상태명이어야 하며 공개 목록 상태가 아니면 400. */
	private static MenuStatus parseStatus(String status) {
		if (status == null) {
			return null;
		}
		for (MenuStatus s : MenuStatus.values()) {
			if (s.name().equals(status) && s.isPublicListed()) {
				return s;
			}
		}
		throw new InvalidStatusFilterException(status);
	}

	@GetMapping("/{slug}")
	PublicMenuDetailResponse get(@PathVariable String slug) {
		Menu menu = service.findPublicBySlug(slug).orElseThrow(() -> new MenuNotFoundException(slug));
		return PublicMenuDetailResponse.of(menu, service.currentPhoto(menu).orElse(null),
				service.currentStatusReason(menu).orElse(null), evidenceService.evidence(menu),
				service.publicStatusHistory(menu));
	}
}
