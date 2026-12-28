package com.dessertpin.revalidate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.survey.SourceType;
import com.dessertpin.survey.StoreMenu;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

class PublicPathsTest extends IntegrationTest {

	@Autowired
	PublicPaths publicPaths;

	@Autowired
	MenuRepository menus;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntityManager entityManager;

	@Autowired
	TransactionTemplate transaction;

	int meringue;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		int sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.50, 126.76);
		int sangdong = PublicFixtures.area(jdbc, "sangdong", "상동", 37.50, 126.75);
		meringue = PublicFixtures.menu(jdbc, "meringue", "머랭쿠키", "TRENDING");
		UUID a = PublicFixtures.publicStore(jdbc, "신중동 가게", 37.50, 126.76, sinjung);
		UUID b = PublicFixtures.publicStore(jdbc, "상동 가게", 37.50, 126.75, sangdong);
		PublicFixtures.sell(jdbc, a, meringue, null, "1 day");
		UUID hidden = PublicFixtures.sell(jdbc, b, meringue, null, "1 day");
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", hidden);
	}

	Menu menu(String slug) {
		return menus.findBySlug(slug).orElseThrow();
	}

	@Test
	void 메뉴를_파는_매장의_모든_상권_경로를_넣는다_숨긴_줄도() {
		List<String> paths = publicPaths.forMenus(List.of(menu("meringue")));
		assertThat(paths).containsExactlyInAnyOrder("/", "/menus/meringue", "/sinjung/meringue",
				"/sangdong/meringue");
		assertThat(paths.get(0)).isEqualTo("/");
	}

	@Test
	void 후보_메뉴만_넘기면_홈만_돌려준다() {
		int cand = PublicFixtures.menu(jdbc, "cand", "후보", "CANDIDATE");
		UUID store = jdbc.queryForObject("select id from stores where name = '신중동 가게'", UUID.class);
		PublicFixtures.sell(jdbc, store, cand, null, "1 day");
		assertThat(publicPaths.forMenus(List.of(menu("cand")))).containsExactly("/");
	}

	@Test
	void 추가_상권도_넣고_중복은_한_번만_넣는다() {
		List<String> paths = publicPaths.forMenus(List.of(menu("meringue"), menu("meringue")),
				List.of("seongsu", "sinjung"));
		assertThat(paths).containsExactlyInAnyOrder("/", "/menus/meringue", "/sinjung/meringue",
				"/sangdong/meringue", "/seongsu/meringue");
	}

	@Test
	void slug를_바꾸면_이전과_새_slug의_메뉴_경로와_상권_경로를_모두_넣는다() {
		jdbc.update("update menus set slug = 'meringue-roll' where id = ?", meringue);
		List<String> paths = publicPaths.forMenuRenamed(menu("meringue-roll"), "meringue");
		assertThat(paths).containsExactlyInAnyOrder("/", "/menus/meringue", "/menus/meringue-roll",
				"/sinjung/meringue", "/sangdong/meringue", "/sinjung/meringue-roll", "/sangdong/meringue-roll");
	}

	@Test
	void slug가_같으면_메뉴_경로를_한_번만_넣는다() {
		List<String> paths = publicPaths.forMenuRenamed(menu("meringue"), "meringue");
		assertThat(paths).containsExactlyInAnyOrder("/", "/menus/meringue", "/sinjung/meringue",
				"/sangdong/meringue");
	}

	@Test
	void flush에서_드러난_제약_위반은_스프링_예외로_던진다() {
		UUID store = jdbc.queryForObject("select id from stores where name = '신중동 가게'", UUID.class);
		Menu menu = menu("meringue");
		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
			// 같은 매장·메뉴의 기본 행이 이미 있어 INSERT는 PublicPaths의 flush에서 실패한다.
			entityManager.persist(StoreMenu.register(store, menu.getId(), SourceType.VISIT, null, null, null,
					null, LocalDate.of(2026, 12, 28), Instant.now()));
			publicPaths.forMenus(List.of(menu));
		})).isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_store_menu_default");
	}
}
