package com.dessertpin.survey;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class CoverageApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	AdminLogin admin;
	int menu;
	int area;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		admin = AdminLogin.login(mvc);
		menu = PublicFixtures.menu(jdbc, "a", "가", "TRENDING");
		area = area("gangnam", "강남역");
	}

	int area(String slug, String name) {
		return PublicFixtures.area(jdbc, slug, name, 37.5, 127.0);
	}

	UUID store(int... areaIds) {
		return PublicFixtures.publicStore(jdbc, "가게", 37.5, 127.0, areaIds);
	}

	UUID sell(UUID storeId) {
		return PublicFixtures.sell(jdbc, storeId, menu, null, "1 day");
	}

	void check(UUID storeId, String result, String ago) {
		jdbc.update("""
				insert into menu_checks(check_session_id, store_id, menu_id, result, checked_at)
				values (gen_random_uuid(), ?, ?, ?, now() - ?::interval)
				""", storeId, menu, result, ago);
	}

	ResultActions coverage(int menuId) throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/menus/" + menuId + "/coverage")));
	}

	ResultActions expectCounts(ResultActions actions, int index, int total, int listed, int notPublic, int ended,
			int notFound, int unchecked) throws Exception {
		String row = "$.areas[" + index + "].";
		return actions.andExpect(status().isOk())
				.andExpect(jsonPath(row + "total").value(total))
				.andExpect(jsonPath(row + "listed").value(listed))
				.andExpect(jsonPath(row + "notPublic").value(notPublic))
				.andExpect(jsonPath(row + "ended").value(ended))
				.andExpect(jsonPath(row + "notFound").value(notFound))
				.andExpect(jsonPath(row + "unchecked").value(unchecked));
	}

	@Test
	void classifiesEachStoreOnce() throws Exception {
		sell(store(area));
		UUID hidden = sell(store(area));
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", hidden);
		UUID endedStore = store(area);
		jdbc.update("update store_menus set is_active = false where id = ?", sell(endedStore));
		// 판매 관계가 있으면 최신 조사 결과가 없음이어도 판매 관계로 분류한다.
		check(endedStore, "NOT_FOUND", "1 hour");
		check(store(area), "NOT_FOUND", "1 hour");
		store(area);

		expectCounts(coverage(menu), 0, 5, 1, 1, 1, 1, 1)
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.areas.length()").value(1))
				.andExpect(jsonPath("$.areas[0].areaId").value(area))
				.andExpect(jsonPath("$.areas[0].areaName").value("강남역"));
	}

	@Test
	void hiddenAndInactiveIsEnded() throws Exception {
		jdbc.update("update store_menus set is_active = false, hidden_at = now(), hidden_reason = 'STALE' where id = ?",
				sell(store(area)));

		expectCounts(coverage(menu), 0, 1, 0, 0, 1, 0, 0);
	}

	@Test
	void listedFollowsThePublicCondition() throws Exception {
		// 매장 비공개: 판매 관계는 활성이지만 공개 화면에는 없다.
		UUID unpublished = store(area);
		sell(unpublished);
		jdbc.update("update stores set is_published = false where id = ?", unpublished);
		// 표시 이름이 있는 줄만 공개돼 있어도 공개 화면에는 판매처로 나온다.
		PublicFixtures.sell(jdbc, store(area), menu, "이름 있는 줄", "1 day");

		expectCounts(coverage(menu), 0, 2, 1, 1, 0, 0, 0);
	}

	@Test
	void inconclusiveOnlyIsUnchecked() throws Exception {
		check(store(area), "INCONCLUSIVE", "1 hour");
		UUID notFound = store(area);
		check(notFound, "NOT_FOUND", "2 hours");
		check(notFound, "INCONCLUSIVE", "1 hour");

		expectCounts(coverage(menu), 0, 2, 0, 0, 0, 1, 1);
	}

	@Test
	void onlyTheLatestConclusiveResultCounts() throws Exception {
		UUID store = store(area);
		check(store, "NOT_FOUND", "2 hours");
		check(store, "FOUND", "1 hour");

		expectCounts(coverage(menu), 0, 1, 0, 0, 0, 0, 1);
	}

	@Test
	void ignoresOtherMenus() throws Exception {
		int other = PublicFixtures.menu(jdbc, "b", "나", "TRENDING");
		UUID store = store(area);
		PublicFixtures.sell(jdbc, store, other, null, "1 day");

		expectCounts(coverage(menu), 0, 1, 0, 0, 0, 0, 1);
	}

	@Test
	void excludesConvenienceAndClosedStores() throws Exception {
		store(area);
		jdbc.update("update stores set store_type = 'CONVENIENCE' where id = ?", store(area));
		jdbc.update("update stores set status = 'CLOSED' where id = ?", store(area));

		expectCounts(coverage(menu), 0, 1, 0, 0, 0, 0, 1);
	}

	@Test
	void storeInTwoAreasCountsInBoth() throws Exception {
		int hongdae = area("hongdae", "홍대");
		sell(store(area, hongdae));

		ResultActions result = coverage(menu).andExpect(jsonPath("$.areas.length()").value(2));
		expectCounts(result, 0, 1, 1, 0, 0, 0, 0);
		expectCounts(result, 1, 1, 1, 0, 0, 0, 0);
	}

	@Test
	void storeWithoutAreaGoesLast() throws Exception {
		int hongdae = area("hongdae", "홍대");
		int garosu = area("garosu", "가로수길");
		store();
		store(hongdae);
		store(area);
		store(garosu);

		coverage(menu).andExpect(jsonPath("$.areas.length()").value(4))
				.andExpect(jsonPath("$.areas[0].areaName").value("가로수길"))
				.andExpect(jsonPath("$.areas[1].areaName").value("강남역"))
				.andExpect(jsonPath("$.areas[2].areaName").value("홍대"))
				.andExpect(jsonPath("$.areas[3].areaName").value("상권 미지정"))
				.andExpect(jsonPath("$.areas[3].areaId").value(Matchers.nullValue()))
				.andExpect(jsonPath("$.areas[3].total").value(1));
	}

	@Test
	void noSurveyableStoreGivesEmptyList() throws Exception {
		coverage(menu).andExpect(status().isOk()).andExpect(jsonPath("$.areas").isEmpty());
	}

	@Test
	void unknownMenuIs404() throws Exception {
		coverage(999).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
	}

	@Test
	void requiresLogin() throws Exception {
		mvc.perform(get("/api/admin/menus/" + menu + "/coverage")).andExpect(status().isUnauthorized());
	}
}
