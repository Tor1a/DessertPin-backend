package com.dessertpin.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class SearchApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	int dubai;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		dubai = menu("dubai-cookie", "두바이 쫀득 쿠키", "TRENDING", "두바이쫀득쿠키");
		term(dubai, "두쫀쿠", "ALIAS");
		int meringue = menu("meringue", "머랭롤", "TRENDING", "머랭롤");
		int strawberry = menu("strawberry-meringue", "딸기 머랭롤", "STEADY", "딸기머랭롤");
		menu("meringue-tart", "머랭 타르트", "CANDIDATE", "머랭타르트");
		menu("old-meringue", "옛 머랭", "ARCHIVED", "옛머랭");
		term(meringue, "노티드", "RELATED_BRAND");
		term(strawberry, "노티드", "RELATED_BRAND");
	}

	private int menu(String slug, String name, String status, String nameTerm) {
		int id = PublicFixtures.menu(jdbc, slug, name, status);
		term(id, nameTerm, "ALIAS");
		return id;
	}

	private void term(int menuId, String term, String relation) {
		jdbc.update("insert into menu_terms(term_normalized, menu_id, relation) values (?, ?, ?)",
				term, menuId, relation);
	}

	private ResultActions search(String q) throws Exception {
		return mvc.perform(get("/api/public/search").param("q", q)).andExpect(status().isOk());
	}

	private <T> T read(String q, String path) throws Exception {
		return JsonPath.read(search(q).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
	}

	private List<String> slugs(String q) throws Exception {
		return read(q, "$.results[*].slug");
	}

	private List<Map<String, Object>> events() {
		return jdbc.queryForList("select query_normalized, result_count, menu_id from search_events order by id");
	}

	@Test
	void 별칭으로_메뉴를_찾는다() throws Exception {
		search("두쫀쿠")
				.andExpect(jsonPath("$.query").value("두쫀쿠"))
				.andExpect(jsonPath("$.results.length()").value(1))
				.andExpect(jsonPath("$.results[0].slug").value("dubai-cookie"))
				.andExpect(jsonPath("$.results[0].name").value("두바이 쫀득 쿠키"))
				.andExpect(jsonPath("$.results[0].status").value("TRENDING"));
	}

	@Test
	void 공백을_없애고_찾는다() throws Exception {
		search(" 두 쫀 쿠 ")
				.andExpect(jsonPath("$.query").value("두쫀쿠"))
				.andExpect(jsonPath("$.results[*].slug").value("dubai-cookie"));
	}

	@Test
	void 포함_일치는_이름순이고_후보는_나오지_않는다() throws Exception {
		List<String> names = read("머랭", "$.results[*].name");

		assertThat(names).containsExactly("딸기 머랭롤", "머랭롤", "옛 머랭");
	}

	@Test
	void 정확_일치가_먼저_나오고_같은_메뉴는_한_번만_나온다() throws Exception {
		assertThat(slugs("머랭롤")).containsExactly("meringue", "strawberry-meringue");
	}

	@Test
	void 관련_브랜드로_여러_메뉴를_찾는다() throws Exception {
		assertThat(slugs("노티드")).containsExactly("strawberry-meringue", "meringue");
	}

	@Test
	void 퍼센트와_밑줄은_와일드카드가_아니다() throws Exception {
		for (String q : List.of("%%", "__", "a_", "머%", "머_롤", "\\\\")) {
			assertThat(slugs(q)).as(q).isEmpty();
		}
		search("%").andExpect(jsonPath("$.query").value(nullValue()));
		search("_").andExpect(jsonPath("$.query").value(nullValue()));
	}

	@Test
	void 결과는_20개까지_준다() throws Exception {
		IntStream.rangeClosed(1, 21).forEach(
				i -> menu("salt-" + i, "소금빵%02d".formatted(i), "STEADY", "소금빵%02d".formatted(i)));

		search("소금빵").andExpect(jsonPath("$.results.length()").value(20));
	}

	@Test
	void 조건에_맞지_않는_검색어는_빈_결과이고_기록하지_않는다() throws Exception {
		for (String q : List.of("a", "가".repeat(31), "", "   ", "%", "_", "머\u0000랭")) {
			search(q)
					.andExpect(jsonPath("$.query").value(nullValue()))
					.andExpect(jsonPath("$.results").isEmpty());
		}
		mvc.perform(get("/api/public/search"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.query").value(nullValue()))
				.andExpect(jsonPath("$.results").isEmpty());

		assertThat(events()).isEmpty();
	}

	@Test
	void 길이_경계의_검색어는_받아들인다() throws Exception {
		search("머랭").andExpect(jsonPath("$.query").value("머랭"));
		search("가".repeat(30)).andExpect(jsonPath("$.query").value("가".repeat(30)));
	}

	@Test
	void 검색어를_기록하고_결과가_하나일_때만_메뉴를_남긴다() throws Exception {
		search("두쫀쿠");
		search("머랭");
		search("없는메뉴");

		assertThat(events()).extracting(e -> e.get("query_normalized"), e -> e.get("result_count"),
				e -> e.get("menu_id"))
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple("두쫀쿠", 1, dubai),
						org.assertj.core.groups.Tuple.tuple("머랭", 3, null),
						org.assertj.core.groups.Tuple.tuple("없는메뉴", 0, null));
	}

	@Test
	void 로그인_없이_부르고_응답은_저장하지_않는다() throws Exception {
		search("두쫀쿠").andExpect(header().string("Cache-Control", containsString("no-store")));
	}
}
