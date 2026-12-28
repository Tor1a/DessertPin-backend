package com.dessertpin.revalidate;

import com.dessertpin.menu.Menu;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공개 내용이 바뀔 때 재생성할 Next.js 경로를 한곳에서 계산한다.
 * {@code @Repository}라서 flush에서 나는 JPA 예외도 스프링의 DataAccessException으로 바뀐다.
 */
@Repository
@RequiredArgsConstructor
@Transactional
public class PublicPaths {

	private final JdbcTemplate jdbc;
	private final EntityManager entityManager;

	/** 홈, 공개 페이지가 있는 메뉴의 페이지와 그 메뉴를 파는 매장들의 상권 × 메뉴 페이지(후보 메뉴는 제외). */
	public List<String> forMenus(Collection<Menu> menus) {
		return forMenus(menus, Set.of());
	}

	/** forMenus에 더해, 매장이 빠져나간 상권처럼 지금은 조인으로 찾을 수 없는 상권도 넣는다. */
	public List<String> forMenus(Collection<Menu> menus, Collection<String> extraAreaSlugs) {
		Set<String> paths = new LinkedHashSet<>(List.of("/"));
		for (Menu menu : menus) {
			if (!menu.getStatus().hasPublicPage()) {
				continue;
			}
			paths.add("/menus/" + menu.getSlug());
			Set<String> areas = new LinkedHashSet<>(areaSlugs(menu));
			areas.addAll(extraAreaSlugs);
			for (String area : areas) {
				paths.add("/" + area + "/" + menu.getSlug());
			}
		}
		return List.copyOf(paths);
	}

	/** 공개 메뉴의 이름·주소가 바뀔 때: 홈, 이전·새 메뉴 주소(같으면 한 번), 상권마다 이전·새 주소. */
	public List<String> forMenuRenamed(Menu menu, String oldSlug) {
		String newSlug = menu.getSlug();
		Set<String> paths = new LinkedHashSet<>(List.of("/", "/menus/" + oldSlug, "/menus/" + newSlug));
		for (String area : areaSlugs(menu)) {
			paths.add("/" + area + "/" + oldSlug);
			paths.add("/" + area + "/" + newSlug);
		}
		return List.copyOf(paths);
	}

	/**
	 * 이 메뉴의 판매 관계(숨김·종료 포함)가 있는 매장들의 모든 상권. 예전에 공개됐던 페이지도 놓치지 않는다.
	 * 같은 트랜잭션에서 JPA로 저장한 판매 관계가 보이도록 먼저 flush한다.
	 */
	private List<String> areaSlugs(Menu menu) {
		entityManager.flush();
		return jdbc.queryForList("""
			select distinct a.slug
			from store_menus sm
			join store_areas sa on sa.store_id = sm.store_id
			join areas a on a.id = sa.area_id
			where sm.menu_id = ?
			order by a.slug
			""", String.class, menu.getId());
	}
}
