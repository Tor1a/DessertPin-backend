package com.dessertpin.revalidate;

import com.dessertpin.menu.Menu;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public record PublicContentChangedEvent(List<String> paths) {

	/** 홈과, 공개 페이지가 있는 메뉴의 페이지(후보 메뉴는 제외). */
	public static PublicContentChangedEvent forMenus(Collection<Menu> menus) {
		List<String> paths = new ArrayList<>(List.of("/"));
		for (Menu menu : menus) {
			if (menu.getStatus().hasPublicPage()) {
				paths.add("/menus/" + menu.getSlug());
			}
		}
		return new PublicContentChangedEvent(paths);
	}

	/** 공개 메뉴의 이름·주소가 바뀔 때: 홈, 이전 주소, 새 주소(같으면 한 번). */
	public static PublicContentChangedEvent forMenuRenamed(String oldSlug, String newSlug) {
		List<String> paths = new ArrayList<>(List.of("/", "/menus/" + oldSlug));
		if (!oldSlug.equals(newSlug)) {
			paths.add("/menus/" + newSlug);
		}
		return new PublicContentChangedEvent(paths);
	}
}
