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
				.andExpect(jsonPath("$[0].length()").value(2))
				.andExpect(jsonPath("$[1].length()").value(2))
				.andExpect(jsonPath("$[2].length()").value(2));
	}

	@Test
	void anonymousCanList() throws Exception {
		mvc.perform(get("/api/public/areas")).andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}
}
