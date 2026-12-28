package com.dessertpin.menu.photo;

import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/admin/menus/{id}/photo")
@RequiredArgsConstructor
public class AdminMenuPhotoController {

	private static final String NO_STORE = "private, no-store";

	private final MenuPhotoService service;

	/** 빠진 항목도 서비스의 안내 문구로 거절하도록 모두 선택값으로 받는다. */
	@PutMapping
	ResponseEntity<MenuPhotoService.PhotoView> upload(@PathVariable Integer id,
			@RequestParam(required = false) MultipartFile file,
			@RequestParam(required = false) String credit,
			@RequestParam(required = false) String rightsConfirmed) throws IOException {
		byte[] bytes = file == null ? new byte[0] : file.getBytes();
		MenuPhotoService.PhotoView photo = service.upload(id, bytes, credit, "true".equals(rightsConfirmed));
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(photo);
	}

	@DeleteMapping
	ResponseEntity<Void> delete(@PathVariable Integer id) {
		service.delete(id);
		return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
	}
}
