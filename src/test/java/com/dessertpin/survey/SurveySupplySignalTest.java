package com.dessertpin.survey;

import static com.dessertpin.survey.SurveyFixtures.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.RecordingPageRevalidator;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class SurveySupplySignalTest extends IntegrationTest {

	static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");
	static final Instant POSTED = NOW.minus(Duration.ofDays(3));
	static final String LINK = "https://example.com/p/L";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	SurveyService service;

	@Autowired
	PlatformTransactionManager txManager;

	AdminLogin admin;
	UUID store;
	int menu;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		clock.set(NOW);
		admin = AdminLogin.login(mvc);
		store = SurveyFixtures.independentStore(jdbc);
		menu = SurveyFixtures.menu(jdbc, "a", "CANDIDATE");
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	ResultActions submit(UUID storeId, UUID sessionId, String... entries) throws Exception {
		return mvc.perform(admin.auth(post("/api/admin/stores/" + storeId + "/checks"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + sessionId + "\",\"entries\":[" + String.join(",", entries) + "]}"));
	}

	ResultActions submit(String... entries) throws Exception {
		return submit(store, UUID.randomUUID(), entries);
	}

	static String found(int menuId, String source, String url, Instant publishedAt, Boolean newLaunch) {
		return "{\"menuId\":" + menuId + ",\"result\":\"FOUND\",\"sourceType\":\"" + source + "\""
				+ (url == null ? "" : ",\"sourceUrl\":\"" + url + "\"")
				+ (publishedAt == null ? "" : ",\"sourcePublishedAt\":\"" + publishedAt + "\"")
				+ (newLaunch == null ? "" : ",\"newLaunch\":" + newLaunch) + "}";
	}

	static String launch(int menuId) {
		return found(menuId, "VISIT", null, null, true);
	}

	Map<String, Object> signal() {
		return jdbc.queryForMap("select * from menu_signals where menu_id = ?", menu);
	}

	Instant observedAt() {
		return ((Timestamp) signal().get("observed_at")).toInstant();
	}

	void externalDemand() {
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', ?)",
				menu, Timestamp.from(NOW));
	}

	ResultActions promote() throws Exception {
		return mvc.perform(admin.auth(patch("/api/admin/menus/" + menu + "/status"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"TRENDING\"}"));
	}

	void rejected(ResultActions result) throws Exception {
		result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 신규_출시를_확인하면_공급_신호를_만들고_판매처를_등재한다() throws Exception {
		submit(found(menu, "PUBLIC_POST", LINK, POSTED, true)).andExpect(status().isOk())
				.andExpect(jsonPath("$.supplySignals").value(1));
		assertThat(signal()).containsEntry("signal_type", "SUPPLY")
				.containsEntry("source_key", "store:" + store)
				.containsEntry("evidence_url", LINK);
		assertThat(observedAt()).isEqualTo(POSTED);
		assertThat((String) signal().get("note")).contains("가게", "공개 게시물");
		assertThat(jdbc.queryForObject("select new_launch from menu_checks", Boolean.class)).isTrue();
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
		assertThat(jdbc.queryForObject("select first_signal_at from menus where id = ?", Timestamp.class, menu)
				.toInstant()).isEqualTo(POSTED);
	}

	@Test
	void 점주_제출은_링크를_옮기지_않고_조사_시각으로_기록한다() throws Exception {
		submit(found(menu, "OWNER_SUBMISSION", LINK, POSTED, true)).andExpect(status().isOk());
		assertThat(signal().get("evidence_url")).isNull();
		assertThat(observedAt()).isEqualTo(NOW);
		assertThat((String) signal().get("note")).contains("점주 제출");
	}

	@Test
	void 방문_확인은_링크를_근거로_남긴다() throws Exception {
		submit(found(menu, "VISIT", LINK, null, true)).andExpect(status().isOk());
		assertThat(signal()).containsEntry("evidence_url", LINK);
		assertThat(observedAt()).isEqualTo(NOW);
		assertThat((String) signal().get("note")).contains("방문 확인");
	}

	@Test
	void 긴_매장_이름은_메모_500자에_맞춰_자른다() throws Exception {
		jdbc.update("update stores set name = repeat('가', 600) where id = ?", store);
		submit(launch(menu)).andExpect(status().isOk());
		assertThat((String) signal().get("note")).hasSize(500).endsWith(" · 방문 확인");
	}

	@Test
	void newLaunch가_없거나_false면_공급_신호가_없다() throws Exception {
		int other = SurveyFixtures.menu(jdbc, "b", "CANDIDATE");
		submit(found(menu, "VISIT", null, null, null), found(other, "VISIT", null, null, false))
				.andExpect(status().isOk()).andExpect(jsonPath("$.supplySignals").value(0));
		assertThat(count(jdbc, "menu_signals")).isZero();
		assertThat(jdbc.queryForList("select new_launch from menu_checks", Boolean.class))
				.containsExactly(false, false);
	}

	@Test
	void 두_매장의_신규_출시와_외부_수요면_승격할_수_있다() throws Exception {
		submit(launch(menu)).andExpect(status().isOk());
		submit(SurveyFixtures.independentStore(jdbc), UUID.randomUUID(), launch(menu)).andExpect(status().isOk())
				.andExpect(jsonPath("$.supplySignals").value(1));
		externalDemand();
		promote().andExpect(status().isOk());
	}

	@Test
	void 한_매장을_두_번_조사해도_승격할_수_없다() throws Exception {
		submit(launch(menu)).andExpect(status().isOk());
		submit(found(menu, "VISIT", null, null, null)).andExpect(status().isOk())
				.andExpect(jsonPath("$.supplySignals").value(0));
		externalDemand();
		promote().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_SIGNALS"));
	}

	@Test
	void 같은_조사를_다시_보내도_신호를_다시_만들지_않는다() throws Exception {
		UUID session = UUID.randomUUID();
		submit(store, session, launch(menu)).andExpect(status().isOk());
		submit(store, session, launch(menu)).andExpect(status().isOk())
				.andExpect(jsonPath("$.alreadyRecorded").value(true))
				.andExpect(jsonPath("$.supplySignals").value(0));
		assertThat(count(jdbc, "menu_signals")).isEqualTo(1);
	}

	@Test
	void 이미_판매처가_있으면_400이고_조사_전체를_되돌린다() throws Exception {
		submit(found(menu, "VISIT", null, null, null)).andExpect(status().isOk());
		int fresh = SurveyFixtures.menu(jdbc, "b", "CANDIDATE");
		rejected(submit(launch(fresh), launch(menu)));
		assertThat(count(jdbc, "menu_signals")).isZero();
		assertThat(count(jdbc, "menu_checks")).isEqualTo(1);
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
	}

	@Test
	void 종료한_판매처의_판매_재개는_신규_출시가_아니다() throws Exception {
		submit(found(menu, "VISIT", null, null, null)).andExpect(status().isOk());
		submit("{\"menuId\":" + menu + ",\"result\":\"ENDED\"}").andExpect(status().isOk());
		rejected(submit(launch(menu)));
		assertThat(jdbc.queryForObject("select is_active from store_menus", Boolean.class)).isFalse();
		assertThat(count(jdbc, "menu_signals")).isZero();
	}

	@Test
	void 표시_이름이_있는_줄만_있어도_신규_출시가_아니다() throws Exception {
		jdbc.update("""
			insert into store_menus(store_id, menu_id, display_name, source_type)
			values (?, ?, '별칭', 'VISIT')
			""", store, menu);
		rejected(submit(launch(menu)));
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
		assertThat(count(jdbc, "menu_signals")).isZero();
	}

	@Test
	void 판매_확인이_아닌_결과의_신규_출시는_400() throws Exception {
		for (String result : new String[] {"NOT_FOUND", "ENDED", "INCONCLUSIVE"}) {
			rejected(submit("{\"menuId\":" + menu + ",\"result\":\"" + result + "\",\"newLaunch\":true}"));
		}
		assertThat(count(jdbc, "menu_checks")).isZero();
		assertThat(count(jdbc, "menu_signals")).isZero();
	}

	@Test
	void 수동_공급_신호가_이미_있으면_건너뛴다() throws Exception {
		jdbc.update("insert into menu_signals (menu_id, signal_type, source_key, observed_at) "
				+ "values (?, 'SUPPLY', ?, ?)", menu, "store:" + store, Timestamp.from(NOW));
		submit(launch(menu)).andExpect(status().isOk()).andExpect(jsonPath("$.supplySignals").value(0));
		assertThat(count(jdbc, "menu_signals")).isEqualTo(1);
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
	}

	@Test
	void 유행_중인_메뉴에도_기록하고_재생성_경로는_같다() throws Exception {
		menu = SurveyFixtures.menu(jdbc, "b", "TRENDING");
		submit(found(menu, "VISIT", null, null, null)).andExpect(status().isOk());
		List<List<String>> without = revalidator.calls();
		revalidator.reset();
		submit(SurveyFixtures.independentStore(jdbc), UUID.randomUUID(), launch(menu)).andExpect(status().isOk())
				.andExpect(jsonPath("$.supplySignals").value(1));
		assertThat(revalidator.calls()).isNotEmpty().isEqualTo(without);
	}

	@Test
	void 오래된_게시물은_신규_출시여도_409이고_신호가_없다() throws Exception {
		submit(found(menu, "PUBLIC_POST", LINK, NOW.minus(Duration.ofDays(31)), true))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVIDENCE_TOO_OLD"));
		assertThat(count(jdbc, "menu_signals")).isZero();
	}

	CompletableFuture<SurveyOutcome> submitInBackground() {
		CheckEntry entry = new CheckEntry(menu, CheckResult.FOUND, SourceType.VISIT, null, null, null, null, true);
		return CompletableFuture.supplyAsync(() -> service.submit(store, UUID.randomUUID(), List.of(entry)));
	}

	// 다른 매장의 조사가 같은 메뉴의 기록을 넣고 아직 커밋하지 않은 상태. 외래 키가 메뉴 행에 key share 잠금을 건다.
	@Test
	void 메뉴를_참조하는_다른_트랜잭션을_기다리지_않는다() {
		new TransactionTemplate(txManager).executeWithoutResult(tx -> {
			jdbc.queryForList("select id from menus where id = ? for key share", menu);
			CompletableFuture<SurveyOutcome> other = submitInBackground();
			assertThat(other).succeedsWithin(Duration.ofSeconds(5));
		});
		assertThat(count(jdbc, "menu_signals")).isEqualTo(1);
	}

	@Test
	void 잠금을_기다리는_동안_바뀐_메뉴_상태를_되돌리지_않는다() throws Exception {
		CountDownLatch locked = new CountDownLatch(1);
		CompletableFuture<Void> promotion = CompletableFuture.runAsync(() -> new TransactionTemplate(txManager)
				.executeWithoutResult(tx -> {
					jdbc.update("update menus set status = 'TRENDING' where id = ?", menu);
					locked.countDown();
					awaitLockWaiter();
				}));
		assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
		CompletableFuture<SurveyOutcome> survey = submitInBackground();
		promotion.get(20, TimeUnit.SECONDS);
		survey.get(20, TimeUnit.SECONDS);
		assertThat(jdbc.queryForObject("select status from menus where id = ?", String.class, menu))
				.isEqualTo("TRENDING");
	}

	private void awaitLockWaiter() {
		for (int i = 0; i < 500; i++) {
			// 통계 조회는 트랜잭션 안에서 처음 값을 계속 돌려주므로 비우고 읽는다.
			jdbc.execute("select pg_stat_clear_snapshot()");
			if (jdbc.queryForObject("select count(*) from pg_stat_activity where wait_event_type = 'Lock'",
					Integer.class) > 0) {
				return;
			}
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
		throw new IllegalStateException("잠금을 기다리는 트랜잭션이 없습니다.");
	}
}
