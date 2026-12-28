package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.menu.dto.UpdateMenuRequest;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 메뉴 상태·주소 변경이 상권 × 메뉴 페이지까지 재생성하는지 본다.
class MenuRevalidatePathsTest extends IntegrationTest {

	@Autowired
	MenuService service;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	int menu;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		int sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.50, 126.76);
		UUID store = PublicFixtures.publicStore(jdbc, "신중동 가게", 37.50, 126.76, sinjung);
		menu = PublicFixtures.menu(jdbc, "dujjonku", "두쫀쿠", "TRENDING");
		PublicFixtures.sell(jdbc, store, menu, null, "1 day");
	}

	@Test
	void 상태를_바꾸면_상권_페이지를_재생성한다() {
		service.changeStatus(menu, MenuStatus.STEADY, null);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku",
				"/sinjung/dujjonku");
	}

	@Test
	void slug를_바꾸면_이전과_새_상권_경로를_모두_재생성한다() {
		service.update(menu, new UpdateMenuRequest(null, "dujjonku-new", null, null, null));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku",
				"/menus/dujjonku-new", "/sinjung/dujjonku", "/sinjung/dujjonku-new");
	}
}
