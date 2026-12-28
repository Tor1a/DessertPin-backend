package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuEvidenceService.MenuEvidence;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.menu.photo.MenuPhotoService.PhotoView;
import java.time.Instant;
import java.util.List;

/** 공개 단건 메뉴. 목록은 PublicMenuResponse를 쓴다. */
public record PublicMenuDetailResponse(String slug, String name, MenuStatus status, Instant trendingAt,
		String description, List<String> ingredients, List<String> textures, PhotoView photo, Instant statusSince,
		String statusReason, MenuEvidence evidence, List<PublicStatusChange> statusHistory) {

	public static PublicMenuDetailResponse of(Menu m, PhotoView photo, String statusReason, MenuEvidence evidence,
			List<PublicStatusChange> statusHistory) {
		return new PublicMenuDetailResponse(m.getSlug(), m.getName(), m.getStatus(), m.getTrendingAt(),
				m.getDescription(), m.getIngredients(), m.getTextures(), photo, m.getStatusChangedAt(), statusReason,
				evidence, statusHistory);
	}
}
