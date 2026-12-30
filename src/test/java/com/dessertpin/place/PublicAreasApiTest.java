package com.dessertpin.place;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class PublicAreasApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
	}

	@Test
	void listsAllAreasByNameThenSlug() throws Exception {
		PublicFixtures.area(jdbc, "seongsu-b", "성수", 37.544, 127.056);
		PublicFixtures.area(jdbc, "seongsu-a", "성수", 37.545, 127.057);
		PublicFixtures.area(jdbc, "mangwon", "망원", 37.556, 126.910);

		mvc.perform(get("/api/public/areas")).andExpect(status().isOk())
				.andExpect(jsonPath("$[*].slug", contains("mangwon", "seongsu-a", "seongsu-b")))
				.andExpect(jsonPath("$[*].name", contains("망원", "성수", "성수")))
				.andExpect(jsonPath("$[0].length()").value(3))
				.andExpect(jsonPath("$[1].length()").value(3))
				.andExpect(jsonPath("$[2].length()").value(3));
	}

	@Test
	void 상권의_지역은_속한_매장_주소에서_가장_많은_지역이고_매장이_없으면_기타다() throws Exception {
		int haenggung = PublicFixtures.area(jdbc, "haenggung", "수원 행궁동", 37.28, 127.01);
		int songdo = PublicFixtures.area(jdbc, "songdo", "송도", 37.39, 126.64);
		PublicFixtures.area(jdbc, "empty", "빈 상권", 37.5, 127.0);
		store("경기도 수원시 팔달구 1", haenggung);
		store("경기도 수원시 팔달구 2", haenggung);
		store("서울특별시 종로구 3", haenggung);
		store("인천광역시 연수구 4", songdo);

		mvc.perform(get("/api/public/areas")).andExpect(status().isOk())
				.andExpect(jsonPath("$[*].slug", contains("empty", "songdo", "haenggung")))
				.andExpect(jsonPath("$[*].region", contains("기타", "인천", "경기")));
	}

	private void store(String address, int areaId) {
		java.util.UUID id = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', ?, 37.5, 127.0, 'INDEPENDENT', 'ACTIVE', true) returning id
			""", java.util.UUID.class, address);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", id, areaId);
	}

	@Test
	void anonymousCanList() throws Exception {
		mvc.perform(get("/api/public/areas")).andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}
}
