package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.report.dto.ReportDecisionRequest;
import com.dessertpin.report.dto.ReportGroup;
import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class AdminReportApiTest extends IntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-28T03:00:00Z");
	private static final String URL = "/api/admin/reports";
	private static final String DECISION = URL + "/decision";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired MutableClock clock;
	@Autowired JsonMapper json;
	@Autowired ReportDecisionService decisions;
	@Autowired TransactionTemplate transactions;

	AdminLogin admin;
	int area;
	int menu;
	UUID store;

	@BeforeEach
	void setUp() throws Exception {
		DbCleaner.clean(jdbc);
		clock.reset();
		admin = AdminLogin.login(mvc);
		clock.set(NOW);
		area = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.503, 126.763);
		menu = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
		store = PublicFixtures.publicStore(jdbc, "나 가게", 37.503, 126.763, area);
	}

	@AfterEach
	void tearDown() {
		clock.reset();
	}

	private long insert(ReportKind kind, UUID storeId, String storeName, UUID visitor, Duration ago) {
		return jdbc.queryForObject("""
				insert into reports(kind, menu_id, store_id, store_name, area_id, visitor_id, created_at)
				values (?, ?, ?, ?, ?, ?, ?) returning id
				""", Long.class, kind.name(), menu, storeId, storeName, storeName == null ? null : area, visitor,
				NOW.minus(ago).atOffset(ZoneOffset.UTC));
	}

	private long ended(Duration ago) {
		return insert(ReportKind.ENDED, store, null, UUID.randomUUID(), ago);
	}

	private long named(String name, Duration ago) {
		return insert(ReportKind.NEW_STORE, null, name, UUID.randomUUID(), ago);
	}

	private long change(String field, Duration ago) {
		return jdbc.queryForObject("""
				insert into reports(kind, change_field, menu_id, store_id, visitor_id, created_at)
				values ('CHANGE', ?, ?, ?, ?, ?) returning id
				""", Long.class, field, menu, store, UUID.randomUUID(), NOW.minus(ago).atOffset(ZoneOffset.UTC));
	}

	private String changeKey() {
		return "CHANGE:" + menu + ":s:" + store;
	}

	private String endedKey() {
		return ReportService.groupKey(ReportKind.ENDED, menu, store, null, null);
	}

	private String namedKey(String name) {
		return ReportService.groupKey(ReportKind.NEW_STORE, menu, null, name, area);
	}

	private ResultActions list() throws Exception {
		return mvc.perform(admin.auth(get(URL))).andExpect(status().isOk());
	}

	private ResultActions decide(Object... pairs) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			body.put((String) pairs[i], pairs[i + 1]);
		}
		return mvc.perform(admin.auth(post(DECISION)).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(body)));
	}

	private ResultActions accept(String key) throws Exception {
		return decide("key", key, "action", "ACCEPT");
	}

	private ResultActions reject(String key) throws Exception {
		return decide("key", key, "action", "REJECT", "reason", "확인 불가");
	}

	private int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	private List<String> statuses() {
		return jdbc.queryForList("select status from reports order by id", String.class);
	}

	@Test
	void groupsSameTarget() throws Exception {
		UUID first = UUID.randomUUID();
		long oldest = insert(ReportKind.ENDED, store, null, first, Duration.ofDays(10));
		long middle = insert(ReportKind.ENDED, store, null, first, Duration.ofDays(2));
		long newest = ended(Duration.ofDays(1));
		jdbc.update("""
				update reports set seen_on = date '2026-12-27', evidence_url = 'https://e.example',
				  store_link = 'https://s.example', purchase_mode = 'WALK_IN', note = '없어짐' where id = ?
				""", newest);

		list().andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.recent.length()").value(0))
				.andExpect(jsonPath("$.pending.length()").value(1))
				.andExpect(jsonPath("$.pending[0].key").value(endedKey()))
				.andExpect(jsonPath("$.pending[0].kind").value("ENDED"))
				.andExpect(jsonPath("$.pending[0].menuId").value(menu))
				.andExpect(jsonPath("$.pending[0].menuName").value("머랭"))
				.andExpect(jsonPath("$.pending[0].storeId").value(store.toString()))
				.andExpect(jsonPath("$.pending[0].storeName").value("나 가게"))
				.andExpect(jsonPath("$.pending[0].areaId").value(nullValue()))
				.andExpect(jsonPath("$.pending[0].areaName").value(nullValue()))
				.andExpect(jsonPath("$.pending[0].reporters").value(2))
				.andExpect(jsonPath("$.pending[0].count").value(3))
				.andExpect(jsonPath("$.pending[0].firstAt").value("2026-12-18T03:00:00Z"))
				.andExpect(jsonPath("$.pending[0].lastAt").value("2026-12-27T03:00:00Z"))
				.andExpect(jsonPath("$.pending[0].status").value("PENDING"))
				.andExpect(jsonPath("$.pending[0].decidedAt").value(nullValue()))
				.andExpect(jsonPath("$.pending[0].decisionReason").value(nullValue()))
				.andExpect(jsonPath("$.pending[0].linkedStoreId").value(nullValue()))
				.andExpect(jsonPath("$.pending[0].items[*].id")
						.value(contains((int) newest, (int) middle, (int) oldest)))
				.andExpect(jsonPath("$.pending[0].items[0].seenOn").value("2026-12-27"))
				.andExpect(jsonPath("$.pending[0].items[0].evidenceUrl").value("https://e.example"))
				.andExpect(jsonPath("$.pending[0].items[0].storeLink").value("https://s.example"))
				.andExpect(jsonPath("$.pending[0].items[0].purchaseMode").value("WALK_IN"))
				.andExpect(jsonPath("$.pending[0].items[0].note").value("없어짐"))
				.andExpect(jsonPath("$.pending[0].items[0].createdAt").value("2026-12-27T03:00:00Z"));
	}

	@Test
	void pendingOrderedByLastAt() throws Exception {
		ended(Duration.ofDays(5));
		named("새 가게", Duration.ofDays(3));
		named("새가게", Duration.ofDays(9));
		named("다른 가게", Duration.ofDays(1));

		list().andExpect(jsonPath("$.pending[*].key")
				.value(contains(namedKey("다른 가게"), namedKey("새 가게"), endedKey())))
				.andExpect(jsonPath("$.pending[1].count").value(2))
				.andExpect(jsonPath("$.pending[1].storeId").value(nullValue()))
				.andExpect(jsonPath("$.pending[1].storeName").value("새 가게"))
				.andExpect(jsonPath("$.pending[1].areaId").value(area))
				.andExpect(jsonPath("$.pending[1].areaName").value("신중동"));
	}

	@Test
	void acceptWithStoreCreatesRecheck() throws Exception {
		ended(Duration.ofDays(2));
		ended(Duration.ofDays(1));
		named("새 가게", Duration.ofDays(1));
		UUID other = PublicFixtures.publicStore(jdbc, "다 가게", 37.503, 126.763, area);

		// 제보에 매장이 있으면 요청의 매장은 쓰지 않는다.
		decide("key", endedKey(), "action", "ACCEPT", "storeId", other).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.key").value(endedKey()))
				.andExpect(jsonPath("$.status").value("ACCEPTED"))
				.andExpect(jsonPath("$.count").value(2))
				.andExpect(jsonPath("$.decidedAt").value("2026-12-28T03:00:00Z"))
				.andExpect(jsonPath("$.decisionReason").value(nullValue()))
				.andExpect(jsonPath("$.linkedStoreId").value(store.toString()));

		assertThat(statuses()).containsExactly("ACCEPTED", "ACCEPTED", "PENDING");
		assertThat(jdbc.queryForMap("select store_id, menu_id, source_kind from store_rechecks"))
				.containsEntry("store_id", store).containsEntry("menu_id", menu).containsEntry("source_kind", "ENDED");

		// 같은 (매장, 메뉴)를 다시 승인하면 요청 시각과 종류를 갱신한다.
		clock.advance(Duration.ofHours(1));
		insert(ReportKind.NEW_STORE, store, null, UUID.randomUUID(), Duration.ZERO);
		accept(ReportService.groupKey(ReportKind.NEW_STORE, menu, store, null, null)).andExpect(status().isOk());

		assertThat(jdbc.queryForMap("""
				select source_kind, requested_at = timestamptz '2026-12-28T04:00:00Z' as updated from store_rechecks
				""")).containsEntry("source_kind", "NEW_STORE").containsEntry("updated", true);
	}

	@Test
	void changeGroupsByStore() throws Exception {
		change("PRICE", Duration.ofDays(2));
		change("DAYS", Duration.ofDays(1));
		ended(Duration.ofDays(3));

		list().andExpect(jsonPath("$.pending[*].key").value(contains(changeKey(), endedKey())))
				.andExpect(jsonPath("$.pending[0].kind").value("CHANGE"))
				.andExpect(jsonPath("$.pending[0].count").value(2))
				.andExpect(jsonPath("$.pending[0].items[*].changeField").value(contains("DAYS", "PRICE")))
				.andExpect(jsonPath("$.pending[1].items[0].changeField").value(nullValue()));
	}

	@Test
	void acceptChangeCreatesRecheckWithChangeKind() throws Exception {
		change("RESERVATION", Duration.ofDays(1));

		accept(changeKey()).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACCEPTED"))
				.andExpect(jsonPath("$.linkedStoreId").value(store.toString()))
				.andExpect(jsonPath("$.items[0].changeField").value("RESERVATION"));

		assertThat(jdbc.queryForMap("select store_id, menu_id, source_kind from store_rechecks"))
				.containsEntry("store_id", store).containsEntry("menu_id", menu).containsEntry("source_kind", "CHANGE");
	}

	@Test
	void changeAcceptRequiresSurveyableStore() throws Exception {
		change("OTHER", Duration.ofDays(1));
		jdbc.update("update stores set status = 'CLOSED' where id = ?", store);

		accept(changeKey()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STORE_NOT_SURVEYABLE"));

		assertThat(statuses()).containsExactly("PENDING");
		assertThat(count("store_rechecks")).isZero();
	}

	@Test
	void acceptNewStoreWithChosenStore() throws Exception {
		named("새 가게", Duration.ofDays(1));

		decide("key", namedKey("새 가게"), "action", "ACCEPT", "storeId", store).andExpect(status().isOk())
				.andExpect(jsonPath("$.storeId").value(nullValue()))
				.andExpect(jsonPath("$.storeName").value("새 가게"))
				.andExpect(jsonPath("$.linkedStoreId").value(store.toString()));

		assertThat(jdbc.queryForMap("select store_id, source_kind from store_rechecks"))
				.containsEntry("store_id", store).containsEntry("source_kind", "NEW_STORE");
	}

	@Test
	void acceptNewStoreRequiresStoreId() throws Exception {
		named("새 가게", Duration.ofDays(1));

		accept(namedKey("새 가게")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STORE_REQUIRED"));

		assertThat(statuses()).containsExactly("PENDING");
		assertThat(count("store_rechecks")).isZero();
	}

	@Test
	void acceptUnknownStore404() throws Exception {
		named("새 가게", Duration.ofDays(1));

		decide("key", namedKey("새 가게"), "action", "ACCEPT", "storeId", UUID.randomUUID())
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));

		assertThat(statuses()).containsExactly("PENDING");
		assertThat(count("store_rechecks")).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "store_type = 'CONVENIENCE'", "store_type = 'UNKNOWN'", "status = 'TEMP_CLOSED'",
			"status = 'CLOSED'" })
	void acceptNonSurveyableStoreIs400(String change) throws Exception {
		// 제보의 매장이든 관리자가 고른 매장이든 조사 화면에 나오지 않으면 승인하지 않는다.
		ended(Duration.ofDays(1));
		named("새 가게", Duration.ofDays(1));
		jdbc.update("update stores set " + change + " where id = ?", store);

		accept(endedKey()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STORE_NOT_SURVEYABLE"));
		decide("key", namedKey("새 가게"), "action", "ACCEPT", "storeId", store).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STORE_NOT_SURVEYABLE"));

		assertThat(statuses()).containsExactly("PENDING", "PENDING");
		assertThat(count("store_rechecks")).isZero();
		reject(endedKey()).andExpect(status().isOk());
	}

	@Test
	void acceptArchivedMenuIs400() throws Exception {
		ended(Duration.ofDays(1));
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", menu);

		accept(endedKey()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MENU_ARCHIVED"));

		assertThat(statuses()).containsExactly("PENDING");
		assertThat(count("store_rechecks")).isZero();
		reject(endedKey()).andExpect(status().isOk());
	}

	@Test
	void rejectRequiresReason() throws Exception {
		ended(Duration.ofDays(1));

		for (String reason : new String[] { null, "", "   ", "가".repeat(201), "a\u0000b" }) {
			decide("key", endedKey(), "action", "REJECT", "reason", reason).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		}
		assertThat(statuses()).containsExactly("PENDING");

		decide("key", endedKey(), "action", "REJECT", "reason", " " + "가".repeat(200) + " ")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"))
				.andExpect(jsonPath("$.decisionReason").value("가".repeat(200)))
				.andExpect(jsonPath("$.linkedStoreId").value(nullValue()));
		assertThat(count("store_rechecks")).isZero();
	}

	@Test
	void missingKeyOrActionIs400() throws Exception {
		decide("action", "ACCEPT").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		decide("key", endedKey()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		decide("key", endedKey(), "action", "HOLD").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void decideTwiceIs409() throws Exception {
		ended(Duration.ofDays(1));
		accept(endedKey()).andExpect(status().isOk());

		reject(endedKey()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_DECIDED"));
		accept("ENDED:999:s:" + store).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_DECIDED"));

		assertThat(statuses()).containsExactly("ACCEPTED");
	}

	@Test
	void groupWithExpandedLongNameCanBeDecided() throws Exception {
		// NFKC는 U+FDFA 한 글자를 여러 글자로 풀어, 50자 이름의 키가 수백 자가 된다.
		String name = "\uFDFA".repeat(50);
		named(name, Duration.ofDays(1));
		String listed = list().andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		String key = json.readTree(listed).get("pending").get(0).get("key").asString();
		assertThat(key.length()).isGreaterThan(700);

		reject(key).andExpect(status().isOk()).andExpect(jsonPath("$.storeName").value(name));

		assertThat(statuses()).containsExactly("REJECTED");
	}

	@Test
	void concurrentSecondDecisionIs409() throws Exception {
		ended(Duration.ofDays(1));
		ReportDecisionRequest request = new ReportDecisionRequest(endedKey(), ReportDecisionRequest.Action.ACCEPT, null,
				null);
		try (var executor = Executors.newSingleThreadExecutor()) {
			// 첫 처리를 커밋하기 전에 두 번째 처리를 시작해, 두 번째가 잠금을 기다리게 만든다.
			Future<ReportGroup> second = transactions.execute(tx -> {
				decisions.decide(request);
				Future<ReportGroup> other = executor.submit(() -> decisions.decide(request));
				awaitLockWait();
				return other;
			});

			assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS)).cause()
					.isInstanceOfSatisfying(ReportDecisionException.class,
							e -> assertThat(e.getCode()).isEqualTo("ALREADY_DECIDED"));
		}
	}

	private void awaitLockWait() {
		Instant deadline = Instant.now().plusSeconds(10);
		// 이 연결은 첫 처리의 트랜잭션 안이므로 통계 스냅숏을 비워야 새 상태가 보인다.
		while (Instant.now().isBefore(deadline)) {
			jdbc.execute("select pg_stat_clear_snapshot()");
			if (jdbc.queryForObject("""
					select count(*) from pg_stat_activity
					where datname = current_database() and wait_event_type = 'Lock'
					""", Integer.class) > 0) {
				return;
			}
			Thread.onSpinWait();
		}
		throw new AssertionError("두 번째 처리가 잠금을 기다리지 않았다");
	}

	@Test
	void reportAfterDecisionStartsNewGroup() throws Exception {
		ended(Duration.ofDays(1));
		reject(endedKey()).andExpect(status().isOk());
		clock.advance(Duration.ofHours(1));
		long later = insert(ReportKind.ENDED, store, null, UUID.randomUUID(), Duration.ZERO);

		list().andExpect(jsonPath("$.pending.length()").value(1))
				.andExpect(jsonPath("$.pending[0].count").value(1))
				.andExpect(jsonPath("$.pending[0].items[0].id").value((int) later))
				.andExpect(jsonPath("$.recent.length()").value(1))
				.andExpect(jsonPath("$.recent[0].count").value(1));

		accept(endedKey()).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));

		// 같은 키라도 따로 처리한 것은 따로 남는다.
		list().andExpect(jsonPath("$.pending.length()").value(0))
				.andExpect(jsonPath("$.recent[*].status").value(contains("ACCEPTED", "REJECTED")));
	}

	@Test
	void recentShowsDecided50() throws Exception {
		for (int i = 0; i < 51; i++) {
			named("가게" + i, Duration.ofDays(1));
			named("가게" + i, Duration.ofDays(2));
			clock.set(NOW.plusSeconds(i));
			reject(namedKey("가게" + i)).andExpect(status().isOk());
		}

		list().andExpect(jsonPath("$.pending.length()").value(0))
				.andExpect(jsonPath("$.recent.length()").value(50))
				.andExpect(jsonPath("$.recent[0].storeName").value("가게50"))
				.andExpect(jsonPath("$.recent[0].count").value(2))
				.andExpect(jsonPath("$.recent[49].storeName").value("가게1"))
				.andExpect(jsonPath("$.recent[49].count").value(2));
	}

	@Test
	void unauthenticated401AndCsrf403() throws Exception {
		ended(Duration.ofDays(1));
		String body = json.writeValueAsString(Map.of("key", endedKey(), "action", "ACCEPT"));

		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mvc.perform(post(DECISION).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden());
		mvc.perform(post(DECISION).session(admin.session()).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden());

		assertThat(statuses()).containsExactly("PENDING");
	}

	@Test
	void acceptDoesNotChangePublicListing() throws Exception {
		PublicFixtures.sell(jdbc, store, menu, null, "1 day");
		ended(Duration.ofDays(1));
		named("새 가게", Duration.ofDays(1));
		UUID other = PublicFixtures.publicStore(jdbc, "다 가게", 37.503, 126.763, area);
		String snapshot = """
				select (select count(*) from public_store_menus) || '/' || (select count(*) from store_menus)
				  || '/' || (select count(*) from stores) || '/' || (select count(*) from menu_signals)
				  || '/' || (select status from menus where id = ?)
				""";
		String before = jdbc.queryForObject(snapshot, String.class, menu);

		accept(endedKey()).andExpect(status().isOk());
		decide("key", namedKey("새 가게"), "action", "ACCEPT", "storeId", other).andExpect(status().isOk());

		assertThat(jdbc.queryForObject(snapshot, String.class, menu)).isEqualTo(before).startsWith("1/1/2/");
	}
}
