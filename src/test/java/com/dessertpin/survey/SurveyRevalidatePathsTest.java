package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.menu.MenuRepository;
import com.dessertpin.revalidate.PublicPaths;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.RecordingPageRevalidator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 조사·판매처 숨김이 상권 × 메뉴 페이지까지 재생성하는지 본다.
class SurveyRevalidatePathsTest extends IntegrationTest {

	static final Instant T0 = Instant.parse("2026-12-21T03:00:00Z");

	@Autowired
	SurveyService surveyService;

	@Autowired
	StoreMenuService storeMenuService;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	MutableClock clock;

	@Autowired
	PublicPaths publicPaths;

	@Autowired
	StoreMenuRepository storeMenus;

	@Autowired
	MenuRepository menus;

	@Autowired
	PlatformTransactionManager txManager;

	UUID store;
	int menu;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		clock.set(T0);
		int sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.50, 126.76);
		store = PublicFixtures.publicStore(jdbc, "신중동 가게", 37.50, 126.76, sinjung);
		menu = PublicFixtures.menu(jdbc, "dujjonku", "두쫀쿠", "TRENDING");
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	@Test
	void 조사로_처음_등록한_판매처의_상권_페이지를_재생성한다() {
		surveyService.submit(store, UUID.randomUUID(), List.of(SurveyFixtures.visit(menu)));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku",
				"/sinjung/dujjonku");
	}

	@Test
	void 판매처를_숨기면_상권_페이지를_재생성한다() {
		surveyService.submit(store, UUID.randomUUID(), List.of(SurveyFixtures.visit(menu)));
		UUID storeMenuId = jdbc.queryForObject("select id from store_menus", UUID.class);
		revalidator.reset();
		storeMenuService.setHidden(storeMenuId, true);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/sinjung/dujjonku");
	}

	@Test
	void 같은_트랜잭션에서_JPA로_저장하고_아직_flush하지_않은_판매처의_상권도_찾는다() {
		List<String> paths = new TransactionTemplate(txManager).execute(status -> {
			storeMenus.save(StoreMenu.register(store, menu, SourceType.VISIT, null, null, null, null,
					LocalDate.of(2026, 12, 21), T0));
			return publicPaths.forMenus(List.of(menus.findById(menu).orElseThrow()));
		});
		assertThat(paths).contains("/sinjung/dujjonku");
	}
}
