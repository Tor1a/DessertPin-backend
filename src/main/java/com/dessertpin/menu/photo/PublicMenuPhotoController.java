package com.dessertpin.menu.photo;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/menus/{slug}/photo")
@RequiredArgsConstructor
public class PublicMenuPhotoController {

	private final MenuPhotoService service;

	/** 주소의 v는 캐시를 나누는 용도라 읽지 않는다. */
	@GetMapping
	ResponseEntity<byte[]> photo(@PathVariable String slug) {
		MenuPhotoStore.PhotoBytes photo = service.publicPhoto(slug);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_TYPE, photo.contentType())
				.header("X-Content-Type-Options", "nosniff")
				.header(HttpHeaders.CONTENT_DISPOSITION, "inline")
				.header(HttpHeaders.CACHE_CONTROL, "public, max-age=31536000, immutable")
				.body(photo.bytes());
	}
}
