package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.StubBlogTitleSource;
import com.dessertpin.support.StubTermClassifier;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class DiscoveryApiTest extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DiscoveryRunner runner;

	@Autowired
	StubBlogTitleSource source;

	@Autowired
	StubTermClassifier classifier;

	AdminLogin admin;

	LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

	@BeforeEach
	void 준비() throws Exception {
		waitUntilIdle();
		DbCleaner.clean(jdbc);
		source.reset();
		classifier.reset();
		admin = AdminLogin.login(mvc);
	}

	@AfterEach
	void 끝날_때까지_기다린다() throws InterruptedException {
		source.reset();
		waitUntilIdle();
	}

	private void waitUntilIdle() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (runner.isRunning() && System.nanoTime() < deadline) {
			Thread.sleep(20);
		}
		assertThat(runner.isRunning()).isFalse();
	}

	long term(String term, String classification, String decision, int postsToday) {
		Long id = jdbc.queryForObject("insert into discovery_terms(term, first_seen_date, classification, decision, "
				+ "example_titles) values (?, ?, ?, ?, ?::text[]) returning id", Long.class, term, today.minusDays(3),
				classification, decision, "{\"예시 제목 하나\",\"예시 제목 둘\"}");
		if (postsToday > 0) {
			daily(id, today, postsToday);
		}
		return id;
	}

	void daily(long termId, LocalDate date, int count) {
		jdbc.update("insert into discovery_term_daily(term_id, post_date, post_count) values (?, ?, ?)", termId, date,
				count);
	}

	long pending(String term, int posts) {
		return term(term, "MENU", "PENDING", posts);
	}

	ResultActions list() throws Exception {
		return mvc.perform(admin.auth(get("/api/admin/discoveries")));
	}

	ResultActions register(long id, String name, String slug) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/discoveries/" + id + "/register"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}"));
	}

	ResultActions merge(long id, int menuId) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/discoveries/" + id + "/merge"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"menuId\":" + menuId + "}"));
	}

	int menu(String name, String slug) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\"}")).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.read(json, "$.id");
	}

	String decision(long id) {
		return jdbc.queryForObject("select decision from discovery_terms where id = ?", String.class, id);
	}

	int menuCount() {
		return jdbc.queryForObject("select count(*) from menus", Integer.class);
	}

	@Test
	void 로그인하지_않으면_401() throws Exception {
		mvc.perform(get("/api/admin/discoveries")).andExpect(status().isUnauthorized());
	}

	@Test
	void 목록은_메뉴로_분류되고_기준_이상이며_결정_전인_단어만() throws Exception {
		pending("두쫀쿠", 9);
		pending("적은단어", 7);
		term("메뉴아님", "NOT_MENU", "PENDING", 20);
		term("미분류", "UNCLASSIFIED", "PENDING", 20);
		term("무시됨", "MENU", "DISMISSED", 20);

		list().andExpect(status().isOk())
				.andExpect(jsonPath("$.running").value(false))
				.andExpect(jsonPath("$.minPosts").value(8))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].term").value("두쫀쿠"))
				.andExpect(jsonPath("$.items[0].recentPosts").value(9))
				.andExpect(jsonPath("$.items[0].previousPosts").value(0))
				.andExpect(jsonPath("$.items[0].exampleTitles.length()").value(2))
				.andExpect(jsonPath("$.items[0].firstSeenDate").value(today.minusDays(3).toString()));
	}

	@Test
	void 이미_등록된_표기는_목록에서_빠진다() throws Exception {
		menu("소금빵", "salt-bread");
		pending("소금빵", 10);

		list().andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void 건수_내림차순으로_정렬하고_전_주_건수를_준다() throws Exception {
		long a = pending("가나다", 9);
		long b = pending("라마바", 12);
		pending("사아자", 9);
		daily(a, today.minusDays(8), 3);
		daily(a, today.minusDays(6), 2); // 최근 7일 안
		daily(a, today.minusDays(14), 5); // 두 주 전: 어느 쪽에도 들지 않는다
		daily(b, today.minusDays(7), 1);

		list().andExpect(jsonPath("$.items.length()").value(3))
				.andExpect(jsonPath("$.items[0].term").value("라마바"))
				.andExpect(jsonPath("$.items[0].recentPosts").value(12))
				.andExpect(jsonPath("$.items[0].previousPosts").value(1))
				.andExpect(jsonPath("$.items[1].term").value("가나다"))
				.andExpect(jsonPath("$.items[1].recentPosts").value(11))
				.andExpect(jsonPath("$.items[1].previousPosts").value(3))
				.andExpect(jsonPath("$.items[2].term").value("사아자"));
	}

	@Test
	void 마지막_실행_기록이_없으면_null() throws Exception {
		list().andExpect(jsonPath("$.lastRun").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void 있으면_상태를_준다() throws Exception {
		jdbc.update("insert into discovery_runs(started_at, finished_at, posts_fetched, new_posts, terms_classified, "
				+ "collect_status, classify_status) values (now() - interval '1 hour', now(), 1, 1, 1, 'OK', 'OK')");
		jdbc.update("insert into discovery_runs(started_at, finished_at, posts_fetched, new_posts, terms_classified, "
				+ "collect_status, classify_status) values (now() - interval '1 minute', now(), 500, 40, 7, "
				+ "'RATE_LIMITED', 'SKIPPED')");

		list().andExpect(jsonPath("$.lastRun.postsFetched").value(500))
				.andExpect(jsonPath("$.lastRun.newPosts").value(40))
				.andExpect(jsonPath("$.lastRun.termsClassified").value(7))
				.andExpect(jsonPath("$.lastRun.collectStatus").value("RATE_LIMITED"))
				.andExpect(jsonPath("$.lastRun.classifyStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.lastRun.startedAt").isString())
				.andExpect(jsonPath("$.lastRun.finishedAt").isString());
	}

	@Test
	void 등록하면_후보_메뉴가_생기고_목록에서_빠진다() throws Exception {
		long id = pending("두쫀쿠", 10);

		String json = register(id, "두바이 쫀득 쿠키", "dubai-chewy-cookie").andExpect(status().isCreated())
				.andExpect(jsonPath("$.menuId").isNumber()).andReturn().getResponse().getContentAsString();
		int menuId = com.jayway.jsonpath.JsonPath.read(json, "$.menuId");

		assertThat(jdbc.queryForObject("select status from menus where id = ?", String.class, menuId))
				.isEqualTo("CANDIDATE");
		assertThat(jdbc.queryForList("select term_normalized from menu_terms where menu_id = ? and relation = 'ALIAS'",
				String.class, menuId)).containsExactlyInAnyOrder("두바이쫀득쿠키", "두쫀쿠");
		assertThat(decision(id)).isEqualTo("REGISTERED");
		assertThat(jdbc.queryForObject("select menu_id from discovery_terms where id = ?", Integer.class, id))
				.isEqualTo(menuId);
		list().andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void 단어와_이름이_같으면_표기를_하나만_만든다() throws Exception {
		long id = pending("소금빵", 10);

		register(id, "소금빵", "salt-bread").andExpect(status().isCreated());

		assertThat(jdbc.queryForObject("select count(*) from menu_terms", Integer.class)).isEqualTo(1);
		assertThat(decision(id)).isEqualTo("REGISTERED");
	}

	@Test
	void 두_번_등록하면_409_DISCOVERY_ALREADY_DECIDED이고_메뉴는_1개() throws Exception {
		long id = pending("두쫀쿠", 10);

		register(id, "두바이 쫀득 쿠키", "dubai-chewy-cookie").andExpect(status().isCreated());
		register(id, "다른 이름", "other-name").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISCOVERY_ALREADY_DECIDED"));

		assertThat(menuCount()).isEqualTo(1);
	}

	@Test
	void slug가_겹치면_실패하고_결정은_PENDING으로_남는다() throws Exception {
		menu("기존 메뉴", "dup-slug");
		long id = pending("두쫀쿠", 10);

		register(id, "두바이 쫀득 쿠키", "dup-slug").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_MENU"));

		assertThat(decision(id)).isEqualTo("PENDING");
		assertThat(menuCount()).isEqualTo(1);
	}

	@Test
	void 별칭_추가가_실패하면_메뉴_생성도_되돌린다() throws Exception {
		int other = menu("다른 메뉴", "other-menu");
		jdbc.update("insert into menu_terms(menu_id, term_normalized, relation) values (?, '두쫀쿠', 'ALIAS')", other);
		long id = term("두쫀쿠", "MENU", "PENDING", 10);

		register(id, "두바이 쫀득 쿠키", "dubai-chewy-cookie").andExpect(status().isConflict());

		assertThat(decision(id)).isEqualTo("PENDING");
		assertThat(menuCount()).isEqualTo(1);
	}

	@Test
	void 입력이_올바르지_않으면_400() throws Exception {
		long id = pending("두쫀쿠", 10);

		register(id, "", "Bad Slug").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 별칭으로_넣으면_기존_메뉴의_표기가_된다() throws Exception {
		int menuId = menu("두바이 쿠키", "dubai-cookie");
		long id = pending("두쫀쿠", 10);

		merge(id, menuId).andExpect(status().isOk()).andExpect(jsonPath("$.menuId").value(menuId));

		assertThat(jdbc.queryForList("select term_normalized from menu_terms where menu_id = ? and relation = 'ALIAS'",
				String.class, menuId)).contains("두쫀쿠");
		assertThat(decision(id)).isEqualTo("MERGED");
		assertThat(jdbc.queryForObject("select menu_id from discovery_terms where id = ?", Integer.class, id))
				.isEqualTo(menuId);
	}

	@Test
	void 보관_메뉴에도_별칭으로_넣을_수_있다() throws Exception {
		int menuId = menu("두바이 쿠키", "dubai-cookie");
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", menuId);
		long id = pending("두쫀쿠", 10);

		merge(id, menuId).andExpect(status().isOk());

		assertThat(decision(id)).isEqualTo("MERGED");
	}

	@Test
	void 없는_메뉴에_별칭으로_넣으면_404() throws Exception {
		long id = pending("두쫀쿠", 10);

		merge(id, 999).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));

		assertThat(decision(id)).isEqualTo("PENDING");
	}

	@Test
	void 이미_결정한_후보를_별칭으로_넣으면_409() throws Exception {
		int menuId = menu("두바이 쿠키", "dubai-cookie");
		long id = term("두쫀쿠", "MENU", "DISMISSED", 10);

		merge(id, menuId).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISCOVERY_ALREADY_DECIDED"));
	}

	@Test
	void 무시하면_204이고_목록에서_빠진다() throws Exception {
		long id = pending("두쫀쿠", 10);

		mvc.perform(admin.auth(post("/api/admin/discoveries/" + id + "/dismiss"))).andExpect(status().isNoContent());

		assertThat(decision(id)).isEqualTo("DISMISSED");
		list().andExpect(jsonPath("$.items.length()").value(0));
		mvc.perform(admin.auth(post("/api/admin/discoveries/" + id + "/dismiss"))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISCOVERY_ALREADY_DECIDED"));
	}

	@Test
	void 없는_id는_404_DISCOVERY_NOT_FOUND() throws Exception {
		mvc.perform(admin.auth(post("/api/admin/discoveries/999/dismiss"))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("DISCOVERY_NOT_FOUND"));
		register(999, "이름", "name").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("DISCOVERY_NOT_FOUND"));
		merge(999, 1).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DISCOVERY_NOT_FOUND"));
	}

	@Test
	void 실행을_시작하면_202() throws Exception {
		mvc.perform(admin.auth(post("/api/admin/discoveries/run"))).andExpect(status().isAccepted());

		waitUntilIdle();
	}

	@Test
	void 실행_중이면_409_DISCOVERY_ALREADY_RUNNING() throws Exception {
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		source.onFetch(() -> {
			entered.countDown();
			try {
				release.await(10, TimeUnit.SECONDS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		source.willReturn("디저트", 1, List.of());

		mvc.perform(admin.auth(post("/api/admin/discoveries/run"))).andExpect(status().isAccepted());
		assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

		mvc.perform(admin.auth(post("/api/admin/discoveries/run"))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISCOVERY_ALREADY_RUNNING"));
		list().andExpect(jsonPath("$.running").value(true));

		release.countDown();
		waitUntilIdle();
	}

	@Test
	void 동시에_두_번_등록해도_메뉴는_하나만_생긴다() throws Exception {
		long id = pending("두쫀쿠", 10);
		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
		CountDownLatch go = new CountDownLatch(1);
		try {
			List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
			for (int i = 0; i < 2; i++) {
				String n = "이름" + i;
				String slug = "name-" + i;
				results.add(pool.submit(() -> {
					go.await();
					return register(id, n, slug).andReturn().getResponse().getStatus();
				}));
			}
			go.countDown();
			List<Integer> statuses = new java.util.ArrayList<>();
			for (var f : results) {
				statuses.add(f.get(20, TimeUnit.SECONDS));
			}
			assertThat(statuses).containsExactlyInAnyOrder(201, 409);
			assertThat(menuCount()).isEqualTo(1);
		}
		finally {
			pool.shutdownNow();
		}
	}

	private void searched(String query, int daysAgo) {
		jdbc.update("insert into search_events(query_normalized, result_count, created_at) "
				+ "values (?, 0, now() - make_interval(days => ?))", query, daysAgo);
	}

	private List<java.util.Map<String, Object>> searchDecisions() {
		return jdbc.queryForList("select query_normalized, action, menu_id, searches_at_decision "
				+ "from search_query_decisions order by query_normalized");
	}

	@Test
	void 등록하면_같은_검색어의_처리_기록이_생긴다() throws Exception {
		searched("두쫀쿠", 1);
		searched("두쫀쿠", 2);
		searched("두쫀쿠", 40);
		long id = pending("두쫀쿠", 10);

		register(id, "두바이 쿠키", "dubai-cookie").andExpect(status().isCreated());

		int menuId = jdbc.queryForObject("select id from menus", Integer.class);
		assertThat(searchDecisions()).containsExactly(java.util.Map.of("query_normalized", "두쫀쿠", "action",
				"REGISTERED", "menu_id", menuId, "searches_at_decision", 2));
	}

	@Test
	void 별칭으로_넣으면_ALIASED_처리_기록이_생긴다() throws Exception {
		searched("두쫀쿠", 1);
		int menuId = menu("두바이 쿠키", "dubai-cookie");

		merge(pending("두쫀쿠", 10), menuId).andExpect(status().isOk());

		assertThat(searchDecisions()).containsExactly(java.util.Map.of("query_normalized", "두쫀쿠", "action",
				"ALIASED", "menu_id", menuId, "searches_at_decision", 1));
	}

	@Test
	void 최근_검색이_없으면_처리_기록을_만들지_않는다() throws Exception {
		searched("두쫀쿠", 40);

		register(pending("두쫀쿠", 10), "두바이 쿠키", "dubai-cookie").andExpect(status().isCreated());

		assertThat(searchDecisions()).isEmpty();
	}

	@Test
	void 이미_처리한_검색어의_기록은_덮어쓰지_않는다() throws Exception {
		searched("두쫀쿠", 1);
		jdbc.update("insert into search_query_decisions(query_normalized, action, searches_at_decision, decided_at) "
				+ "values ('두쫀쿠', 'DISMISSED', 7, now())");

		register(pending("두쫀쿠", 10), "두바이 쿠키", "dubai-cookie").andExpect(status().isCreated());

		assertThat(searchDecisions()).singleElement()
				.satisfies(row -> assertThat(row).containsEntry("action", "DISMISSED")
						.containsEntry("menu_id", null).containsEntry("searches_at_decision", 7));
	}

	@Test
	void CSRF_토큰이_없으면_403() throws Exception {
		mvc.perform(post("/api/admin/discoveries/run").session(admin.session())).andExpect(status().isForbidden());
	}
}
