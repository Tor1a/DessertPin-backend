package com.dessertpin.menu.dto;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.signal.SignalProgress;
import java.time.Instant;

public record AdminMenuResponse(Integer id, String slug, String name, MenuStatus status, Instant detectedAt,
		Instant trendingAt, SignalProgress progress) {

	/** 근거 현황 없이 만든다. 목록 밖의 응답(등록·수정)에 쓴다. */
	public static AdminMenuResponse from(Menu m) {
		return from(m, null);
	}

	public static AdminMenuResponse from(Menu m, SignalProgress progress) {
		return new AdminMenuResponse(m.getId(), m.getSlug(), m.getName(), m.getStatus(), m.getDetectedAt(),
				m.getTrendingAt(), progress);
	}
}
