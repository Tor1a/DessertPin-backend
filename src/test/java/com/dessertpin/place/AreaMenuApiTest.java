package com.dessertpin.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AreaMenuApiTest extends IntegrationTest {

	private static final double CENTER_LAT = 37.503;
	private static final double CENTER_LNG = 126.763;
	// 위도 1m에 해당하는 도(지구 반지름 6,371km 기준).
	private static final double DEGREES_PER_METER = 1 / 111_194.93;

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	int sinjung;
	int sangdong;
	int seongsu;
	int meringue;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", CENTER_LAT, CENTER_LNG);
		sangdong = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		seongsu = PublicFixtures.area(jdbc, "seongsu", "성수", 37.544, 127.056);
		meringue = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
	}

	private ResultActions areaMenu(String areaSlug, String menuSlug) throws Exception {
		return mvc.perform(get("/api/public/areas/{areaSlug}/menus/{menuSlug}", areaSlug, menuSlug));
	}

	/** 신중동 중심에서 북쪽으로 meters만큼 떨어진 곳에서 머랭을 파는 공개 매장. */
	private UUID seller(String name, double meters, int... areaIds) {
		UUID storeId = PublicFixtures.publicStore(jdbc, name, CENTER_LAT + meters * DEGREES_PER_METER, CENTER_LNG,
				areaIds);
		PublicFixtures.sell(jdbc, storeId, meringue, null, "1 day");
		return storeId;
	}

	@Test
	void 상권의_매장을_중심에서_가까운_순으로_거리와_함께_준다() throws Exception {
		seller("천미터", 1000, sinjung);
		seller("백미터", 100, sinjung);
		seller("오백미터", 500, sinjung);
		PublicFixtures.chainNote(jdbc, meringue, "가마트", "https://chain/a", java.time.LocalDate.of(2026, 12, 1));

		String body = areaMenu("sinjung", "meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.area.slug").value("sinjung"))
				.andExpect(jsonPath("$.area.name").value("신중동"))
				.andExpect(jsonPath("$.area.centerLat").value(CENTER_LAT))
				.andExpect(jsonPath("$.area.centerLng").value(CENTER_LNG))
				.andExpect(jsonPath("$.menu.slug").value("meringue"))
				.andExpect(jsonPath("$.menu.name").value("머랭"))
				.andExpect(jsonPath("$.menu.status").value("TRENDING"))
				.andExpect(jsonPath("$.menu.trendingAt").isNotEmpty())
				.andExpect(jsonPath("$.stores.length()").value(3))
				.andExpect(jsonPath("$.stores[0].name").value("백미터"))
				.andExpect(jsonPath("$.stores[1].name").value("오백미터"))
				.andExpect(jsonPath("$.stores[2].name").value("천미터"))
				.andExpect(jsonPath("$.chainNotes[0].brandName").value("가마트"))
				.andExpect(jsonPath("$.nearest").value(nullValue()))
				.andReturn().getResponse().getContentAsString();

		List<Integer> distances = JsonPath.read(body, "$.stores[*].distanceMeters");
		assertThat(distances.get(0)).isBetween(95, 105);
		assertThat(distances.get(1)).isBetween(495, 505);
		assertThat(distances.get(2)).isBetween(995, 1005);
	}

	@Test
	void 거리가_같으면_이름순이다() throws Exception {
		seller("나", 100, sinjung);
		seller("가", 100, sinjung);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.stores[0].name").value("가"))
				.andExpect(jsonPath("$.stores[1].name").value("나"));
	}

	@Test
	void 다른_상권의_매장은_나오지_않는다() throws Exception {
		seller("신중동가게", 500, sinjung);
		seller("상동가게", 100, sangdong);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].name").value("신중동가게"))
				.andExpect(jsonPath("$.nearest").value(nullValue()));
	}

	@Test
	void 여러_상권에_속한_매장은_상권을_모두_담는다() throws Exception {
		seller("경계가게", 100, sinjung, sangdong);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.stores[0].areas.length()").value(2))
				.andExpect(jsonPath("$.stores[0].areas[0].slug").value("sangdong"))
				.andExpect(jsonPath("$.stores[0].areas[1].slug").value("sinjung"));
	}

	@Test
	void 상권에_매장이_없으면_상권_중심에서_가장_가까운_매장을_알려_준다() throws Exception {
		seller("성수가게", 25_000, seongsu);
		seller("상동가게", 900, sangdong);

		areaMenu("sinjung", "meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(0))
				.andExpect(jsonPath("$.nearest.storeName").value("상동가게"))
				.andExpect(jsonPath("$.nearest.areaName").value("상동"));
	}

	@Test
	void 가장_가까운_매장의_거리가_같으면_이름순이다() throws Exception {
		seller("나", 900, sangdong);
		seller("가", 900, seongsu);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.nearest.storeName").value("가"))
				.andExpect(jsonPath("$.nearest.areaName").value("성수"));
	}

	@Test
	void 가장_가까운_매장에_상권이_없으면_상권_이름은_null이다() throws Exception {
		seller("외딴집", 900);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.nearest.storeName").value("외딴집"))
				.andExpect(jsonPath("$.nearest.areaName").value(nullValue()));
	}

	@Test
	void 공개_판매처가_어디에도_없으면_nearest도_없다() throws Exception {
		areaMenu("sinjung", "meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(0))
				.andExpect(jsonPath("$.nearest").value(nullValue()));
	}

	@Test
	void 없는_상권은_404다() throws Exception {
		areaMenu("none", "meringue").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("AREA_NOT_FOUND"));
	}

	@Test
	void 없는_메뉴와_후보_메뉴는_404다() throws Exception {
		PublicFixtures.menu(jdbc, "candidate", "후보", "CANDIDATE");

		for (String slug : List.of("candidate", "none")) {
			areaMenu("sinjung", slug).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
		}
	}

	@Test
	void 보관_메뉴는_200이지만_매장도_nearest도_otherAreas도_없다() throws Exception {
		seller("상동가게", 900, sangdong);
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", meringue);

		areaMenu("sinjung", "meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.menu.status").value("ARCHIVED"))
				.andExpect(jsonPath("$.stores.length()").value(0))
				.andExpect(jsonPath("$.nearest").value(nullValue()))
				.andExpect(jsonPath("$.otherAreas").isArray())
				.andExpect(jsonPath("$.otherAreas").isEmpty());
	}

	/** 신중동 중심에서 북쪽으로 meters만큼 떨어진 곳이 중심인 상권. */
	private int areaAt(String slug, String name, double meters) {
		return PublicFixtures.area(jdbc, slug, name, CENTER_LAT + meters * DEGREES_PER_METER, CENTER_LNG);
	}

	@Test
	void 상권에_매장이_없으면_판매처가_있는_다른_상권을_중심_거리순으로_준다() throws Exception {
		// 이름순(가 → 나)과 거리순이 반대다.
		int far = areaAt("far", "가먼곳", 5000);
		int near = areaAt("near", "나가까운곳", 1000);
		seller("먼가게", 100, far);
		UUID first = seller("가까운가게1", 9000, near);
		UUID second = seller("가까운가게2", 9100, near);
		firstSeenOn(first, "2026-12-01");
		firstSeenOn(second, "2026-12-20");
		jdbc.update("update store_menus set first_seen_on = null where store_id not in (?, ?)", first, second);

		areaMenu("sinjung", "meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.otherAreas.length()").value(2))
				.andExpect(jsonPath("$.otherAreas[0].slug").value("near"))
				.andExpect(jsonPath("$.otherAreas[0].name").value("나가까운곳"))
				.andExpect(jsonPath("$.otherAreas[0].storeCount").value(2))
				.andExpect(jsonPath("$.otherAreas[0].latestFirstSeenOn").value("2026-12-20"))
				.andExpect(jsonPath("$.otherAreas[1].slug").value("far"))
				.andExpect(jsonPath("$.otherAreas[1].storeCount").value(1))
				.andExpect(jsonPath("$.otherAreas[1].latestFirstSeenOn").value(nullValue()));
	}

	private void firstSeenOn(UUID storeId, String date) {
		jdbc.update("update store_menus set first_seen_on = ?::date where store_id = ?", date, storeId);
	}

	@Test
	void 다른_상권은_최대_5개다() throws Exception {
		for (int i = 6; i >= 1; i--) {
			seller("가게" + i, 100, areaAt("area" + i, "상권" + i, i * 1000));
		}

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.otherAreas.length()").value(5))
				.andExpect(jsonPath("$.otherAreas[*].slug",
						contains("area1", "area2", "area3", "area4", "area5")));
	}

	@Test
	void 중심_거리가_같으면_이름순이고_이름도_같으면_slug순이다() throws Exception {
		seller("가게1", 100, areaAt("a", "하", 1000));
		seller("가게2", 100, areaAt("c", "가", 1000));
		seller("가게3", 100, areaAt("b", "가", 1000));

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.otherAreas[*].slug", contains("b", "c", "a")));
	}

	@Test
	void 상권에_매장이_있으면_otherAreas는_빈_배열이다() throws Exception {
		seller("신중동가게", 100, sinjung);
		seller("상동가게", 900, sangdong);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.otherAreas").isArray())
				.andExpect(jsonPath("$.otherAreas").isEmpty());
	}

	@Test
	void 숨김_매장과_편의점과_다른_메뉴만_파는_상권은_otherAreas에_없다() throws Exception {
		UUID unpublished = seller("비공개", 100, areaAt("d", "디", 1000));
		jdbc.update("update stores set is_published = false where id = ?", unpublished);
		UUID chain = seller("편의점", 100, areaAt("e", "이", 2000));
		jdbc.update("update stores set store_type = 'CONVENIENCE' where id = ?", chain);
		UUID otherMenuStore = PublicFixtures.publicStore(jdbc, "다른메뉴", CENTER_LAT, CENTER_LNG,
				areaAt("f", "에프", 3000));
		PublicFixtures.sell(jdbc, otherMenuStore, PublicFixtures.menu(jdbc, "other", "다른", "TRENDING"), null,
				"1 day");
		seller("상동가게", 900, sangdong);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.otherAreas[*].slug", contains("sangdong")));
	}

	@Test
	void 여러_상권에_속한_매장은_각_상권에서_한_번씩_센다() throws Exception {
		UUID both = seller("경계가게", 100, sangdong, seongsu);
		PublicFixtures.sell(jdbc, both, meringue, "딸기", "1 day");
		seller("성수가게", 25_000, seongsu);

		areaMenu("sinjung", "meringue").andExpect(jsonPath("$.otherAreas[*].slug", contains("sangdong", "seongsu")))
				.andExpect(jsonPath("$.otherAreas[*].storeCount", contains(1, 2)));
	}
}
