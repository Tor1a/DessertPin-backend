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
}
