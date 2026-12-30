package com.dessertpin.menu;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.PublicFixtures;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class PublicMenuDetailApiTest extends IntegrationTest {

	/** 서울에서는 2026-12-28 00:30, UTC로는 아직 27일이다. */
	static final Instant NOW = Instant.parse("2026-12-27T15:30:00Z");
	static final LocalDate TODAY = LocalDate.parse("2026-12-28");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		clock.set(NOW);
	}

	@AfterEach
	void 시계_복원() {
		clock.reset();
	}

	int menu(String status) {
		return PublicFixtures.menu(jdbc, "dujjonku", "두쫀쿠", status);
	}

	ResultActions detail() throws Exception {
		return mvc.perform(get("/api/public/menus/dujjonku")).andExpect(status().isOk());
	}

	@Test
	void 소개와_사진과_단계를_싣는다() throws Exception {
		int id = menu("TRENDING");
		jdbc.update("update menus set description = '쫀득한 쿠키', ingredients = array['피스타치오','카다이프'],"
				+ " textures = array['쫀득','바삭'], status_changed_at = '2026-12-03T01:00:00Z' where id = ?", id);
		jdbc.update("insert into menu_photos(menu_id, content_type, bytes, sha256, credit, rights_confirmed_at,"
				+ " uploaded_at) values (?, 'image/png', ?, ?, '@store', now(), now())",
				id, new byte[] {1}, "abcdef012345" + "0".repeat(52));
		jdbc.update("insert into menu_status_changes(menu_id, from_status, to_status, public_reason, changed_at)"
				+ " values (?, 'CANDIDATE', 'TRENDING', '방송에 나왔어요', '2026-12-03T01:00:00Z')", id);

		detail()
				.andExpect(jsonPath("$.slug").value("dujjonku"))
				.andExpect(jsonPath("$.name").value("두쫀쿠"))
				.andExpect(jsonPath("$.status").value("TRENDING"))
				.andExpect(jsonPath("$.trendingAt").isString())
				.andExpect(jsonPath("$.description").value("쫀득한 쿠키"))
				.andExpect(jsonPath("$.ingredients[0]").value("피스타치오"))
				.andExpect(jsonPath("$.ingredients[1]").value("카다이프"))
				.andExpect(jsonPath("$.textures[1]").value("바삭"))
				.andExpect(jsonPath("$.photo.url").value("/api/public/menus/dujjonku/photo?v=abcdef012345"))
				.andExpect(jsonPath("$.photo.credit").value("@store"))
				.andExpect(jsonPath("$.statusSince").value("2026-12-03T01:00:00Z"))
				.andExpect(jsonPath("$.statusReason").value("방송에 나왔어요"))
				.andExpect(jsonPath("$.evidence.search").value((Object) null))
				.andExpect(jsonPath("$.evidence.newLaunchStoreCount").value(0))
				.andExpect(jsonPath("$.evidence.newLaunchWindowDays").value(15));
	}

	@Test
	void 사진이_없으면_photo는_null() throws Exception {
		menu("TRENDING");
		detail()
				.andExpect(jsonPath("$.photo").value((Object) null))
				.andExpect(jsonPath("$.description").value((Object) null))
				.andExpect(jsonPath("$.statusReason").value((Object) null))
				.andExpect(jsonPath("$.ingredients").isEmpty())
				.andExpect(jsonPath("$.textures").isEmpty());
	}

	UUID store(String name, String type) {
		UUID id = PublicFixtures.publicStore(jdbc, name, 37.5, 127.0);
		jdbc.update("update stores set store_type = ? where id = ?", type, id);
		return id;
	}

	void supply(int menuId, String sourceKey, int daysAgo) {
		jdbc.update("insert into menu_signals(menu_id, signal_type, source_key, observed_at)"
				+ " values (?, 'SUPPLY', ?, ?)", menuId, sourceKey,
				Timestamp.from(NOW.minus(Duration.ofDays(daysAgo))));
	}

	@Test
	void 신규_출시_매장은_개인_매장과_체인_지점_store_신호만_센다() throws Exception {
		int id = menu("TRENDING");
		UUID first = store("개인1", "INDEPENDENT");
		supply(id, "store:" + first, 1);
		supply(id, "store:" + first, 2);
		supply(id, "store:" + store("개인2", "INDEPENDENT"), 14);
		supply(id, "store:" + store("편의점", "CONVENIENCE"), 1);
		supply(id, "cafe.manual", 1);
		supply(id, "store:not-a-uuid", 1);
		supply(id, "store:" + store("개인3", "INDEPENDENT"), 16);

		detail()
				.andExpect(jsonPath("$.evidence.newLaunchStoreCount").value(2))
				.andExpect(jsonPath("$.evidence.newLaunchWindowDays").value(15));
	}

	void snapshot(int menuId, LocalDate endDate, Double riseRatio) {
		jdbc.update("delete from menu_trend_snapshots");
		jdbc.update("insert into menu_trend_snapshots(menu_id, source, fetched_at, end_date, recent_avg,"
				+ " baseline_avg, rise_ratio, is_rising, weekly_averages, keywords)"
				+ " values (?, 'naver-datalab', now(), ?, 42.1, 13.0, ?, true, array[1.0]::double precision[],"
				+ " array['두쫀쿠'])", menuId, endDate, riseRatio);
	}

	@Test
	void 검색_근거는_14일_이내_스냅샷만() throws Exception {
		int id = menu("TRENDING");
		LocalDate end = TODAY.minusDays(14);
		snapshot(id, end, 3.24);
		detail()
				.andExpect(jsonPath("$.evidence.search.recentAvg").value(42.1))
				.andExpect(jsonPath("$.evidence.search.baselineAvg").value(13.0))
				.andExpect(jsonPath("$.evidence.search.riseRatio").value(3.24))
				.andExpect(jsonPath("$.evidence.search.recentFrom").value(end.minusDays(6).toString()))
				.andExpect(jsonPath("$.evidence.search.recentTo").value(end.toString()))
				.andExpect(jsonPath("$.evidence.search.source").value("네이버 검색"));

		snapshot(id, end, null);
		detail()
				.andExpect(jsonPath("$.evidence.search.recentAvg").value(42.1))
				.andExpect(jsonPath("$.evidence.search.riseRatio").value((Object) null));

		snapshot(id, TODAY.minusDays(15), 3.24);
		detail().andExpect(jsonPath("$.evidence.search").value((Object) null));
	}

	@Test
	void searchEvidenceIncludesEightWeeksOldestFirst() throws Exception {
		int id = menu("TRENDING");
		LocalDate end = TODAY.minusDays(1);
		snapshot(id, end, 3.24);
		jdbc.update("update menu_trend_snapshots set weekly_averages = array[1,2,3,4,5,6,7,8]::double precision[]");

		detail()
				.andExpect(jsonPath("$.evidence.search.weekly.length()").value(8))
				.andExpect(jsonPath("$.evidence.search.weekly[0].from").value(end.minusDays(55).toString()))
				.andExpect(jsonPath("$.evidence.search.weekly[0].to").value(end.minusDays(49).toString()))
				.andExpect(jsonPath("$.evidence.search.weekly[0].avg").value(1.0))
				.andExpect(jsonPath("$.evidence.search.weekly[7].from").value(end.minusDays(6).toString()))
				.andExpect(jsonPath("$.evidence.search.weekly[7].to").value(end.toString()))
				.andExpect(jsonPath("$.evidence.search.weekly[7].avg").value(8.0));
	}

	@Test
	void staleSearchHasNoWeekly() throws Exception {
		int id = menu("TRENDING");
		snapshot(id, TODAY.minusDays(15), 3.24);

		detail().andExpect(jsonPath("$.evidence.search").value((Object) null));
	}

	@Test
	void 보관_메뉴는_근거가_null() throws Exception {
		int id = menu("ARCHIVED");
		jdbc.update("update menus set description = '추억의 맛' where id = ?", id);
		snapshot(id, TODAY.minusDays(1), 3.0);
		supply(id, "store:" + store("개인1", "INDEPENDENT"), 1);

		detail()
				.andExpect(jsonPath("$.evidence").value((Object) null))
				.andExpect(jsonPath("$.status").value("ARCHIVED"))
				.andExpect(jsonPath("$.description").value("추억의 맛"))
				.andExpect(jsonPath("$.statusSince").isString());
	}

	void changeStatus(AdminLogin admin, int menuId, String next, String reason) throws Exception {
		mvc.perform(admin.auth(patch("/api/admin/menus/" + menuId + "/status")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"" + next + "\",\"publicReason\":\"" + reason + "\"}"))
				.andExpect(status().isOk());
	}

	void change(int menuId, String from, String to, String reason, Instant changedAt) {
		jdbc.update("insert into menu_status_changes(menu_id, from_status, to_status, public_reason, changed_at)"
				+ " values (?, ?, ?, ?, ?)", menuId, from, to, reason, Timestamp.from(changedAt));
	}

	@Test
	void statusHistoryNewestFirstWithFirstPublicFlag() throws Exception {
		int id = menu("CANDIDATE");
		jdbc.update("insert into menu_signals(menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', ?)",
				id, Timestamp.from(NOW));
		supply(id, "cafe.a", 0);
		supply(id, "cafe.b", 0);
		AdminLogin admin = AdminLogin.login(mvc);
		changeStatus(admin, id, "TRENDING", "A");
		clock.set(NOW.plus(Duration.ofDays(1)));
		changeStatus(admin, id, "STEADY", "B");

		detail()
				.andExpect(jsonPath("$.statusHistory.length()").value(2))
				.andExpect(jsonPath("$.statusHistory[0].status").value("STEADY"))
				.andExpect(jsonPath("$.statusHistory[0].changedAt").value("2026-12-28T15:30:00Z"))
				.andExpect(jsonPath("$.statusHistory[0].reason").value("B"))
				.andExpect(jsonPath("$.statusHistory[0].firstPublic").value(false))
				.andExpect(jsonPath("$.statusHistory[1].status").value("TRENDING"))
				.andExpect(jsonPath("$.statusHistory[1].changedAt").value("2026-12-27T15:30:00Z"))
				.andExpect(jsonPath("$.statusHistory[1].reason").value("A"))
				.andExpect(jsonPath("$.statusHistory[1].firstPublic").value(true));
	}

	@Test
	void statusHistoryEmptyWhenNoChanges() throws Exception {
		menu("TRENDING");

		detail()
				.andExpect(jsonPath("$.statusHistory").isArray())
				.andExpect(jsonPath("$.statusHistory").isEmpty());
	}

	@Test
	void statusHistoryCapsAt20() throws Exception {
		int id = menu("TRENDING");
		for (int i = 1; i <= 22; i++) {
			change(id, "STEADY", "FADING", "r" + i, NOW.minus(Duration.ofDays(30 - i)));
		}

		detail()
				.andExpect(jsonPath("$.statusHistory.length()").value(20))
				.andExpect(jsonPath("$.statusHistory[0].reason").value("r22"))
				.andExpect(jsonPath("$.statusHistory[19].reason").value("r3"));
	}

	@Test
	void statusHistoryHidesCandidateStage() throws Exception {
		int id = menu("TRENDING");
		change(id, "TRENDING", "CANDIDATE", "비공개", NOW);

		detail().andExpect(jsonPath("$.statusHistory").isEmpty());
	}

	@Test
	void 후보_메뉴는_404() throws Exception {
		menu("CANDIDATE");
		mvc.perform(get("/api/public/menus/dujjonku")).andExpect(status().isNotFound());
	}

	@Test
	void 목록_API는_예전_모양_그대로() throws Exception {
		menu("TRENDING");
		mvc.perform(get("/api/public/menus")).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].slug").value("dujjonku"))
				.andExpect(jsonPath("$[0].evidence").doesNotExist())
				.andExpect(jsonPath("$[0].description").doesNotExist())
				.andExpect(jsonPath("$[0].length()").value(4));
	}
}
