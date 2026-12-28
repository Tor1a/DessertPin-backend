package com.dessertpin.survey;

import static com.dessertpin.survey.SurveyFixtures.count;
import static com.dessertpin.survey.SurveyFixtures.entry;
import static com.dessertpin.survey.SurveyFixtures.independentStore;
import static com.dessertpin.survey.SurveyFixtures.menu;
import static com.dessertpin.survey.SurveyFixtures.post;
import static com.dessertpin.survey.SurveyFixtures.visit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.store.StoreRepository;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.RecordingPageRevalidator;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class SurveyServiceTest extends IntegrationTest {

	static final Instant T0 = Instant.parse("2026-12-21T03:00:00Z");

	@Autowired
	SurveyService service;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	MutableClock clock;

	@Autowired
	StoreRepository stores;

	@Autowired
	PlatformTransactionManager transactionManager;

	UUID store;
	int menu;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		clock.set(T0);
		store = independentStore(jdbc);
		menu = menu(jdbc, "dujjonku", "TRENDING");
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	SurveyOutcome submit(CheckEntry... entries) {
		return service.submit(store, UUID.randomUUID(), List.of(entries));
	}

	/** 새 조사 번호로 제출하고 시계를 1분 보낸다(조사 순서가 시각으로 구분되게). */
	void found() {
		submit(entry(menu, CheckResult.FOUND));
		clock.advance(Duration.ofMinutes(1));
	}

	void notFound() {
		submit(entry(menu, CheckResult.NOT_FOUND));
		clock.advance(Duration.ofMinutes(1));
	}

	Map<String, Object> row() {
		return jdbc.queryForMap("select * from store_menus where store_id = ? and menu_id = ?", store, menu);
	}

	void seedActive() {
		submit(visit(menu));
		clock.advance(Duration.ofMinutes(1));
	}

	@Test
	void 판매_확인은_판매_관계를_만든다() {
		SurveyOutcome outcome = submit(visit(menu));
		assertThat(outcome).isEqualTo(new SurveyOutcome(false, 1, 0, true));
		Map<String, Object> r = row();
		assertThat(r.get("is_active")).isEqualTo(true);
		assertThat(r.get("last_verified_at")).isNotNull();
		assertThat(r.get("published_at")).isNotNull();
		assertThat(r.get("purchase_mode")).isEqualTo("UNKNOWN");
		assertThat(r.get("source_type")).isEqualTo("VISIT");
		assertThat(r.get("hidden_at")).isNull();
		assertThat(r.get("display_name")).isNull();
	}

	CheckEntry visitWith(PurchaseMode mode, String note) {
		return new CheckEntry(menu, CheckResult.FOUND, SourceType.VISIT, null, null, mode, note, null);
	}

	CheckEntry recheckWith(PurchaseMode mode, String note) {
		return new CheckEntry(menu, CheckResult.FOUND, null, null, null, mode, note, null);
	}

	@Test
	void 새_판매처에_구매_방식과_판매_조건을_저장한다_조건은_다듬는다() {
		submit(visitWith(PurchaseMode.RESERVATION, "  금·토만  "));
		assertThat(row().get("purchase_mode")).isEqualTo("RESERVATION");
		assertThat(row().get("sale_note")).isEqualTo("금·토만");
	}

	@Test
	void 새_판매처에_빈_판매_조건은_null이다() {
		submit(visitWith(null, "   "));
		assertThat(row().get("purchase_mode")).isEqualTo("UNKNOWN");
		assertThat(row().get("sale_note")).isNull();
	}

	@Test
	void 보이는_판매처에_구매_방식과_판매_조건을_바꾼다() {
		seedActive();
		submit(recheckWith(PurchaseMode.DELIVERY_ONLY, " 택배만 "));
		assertThat(row().get("purchase_mode")).isEqualTo("DELIVERY_ONLY");
		assertThat(row().get("sale_note")).isEqualTo("택배만");
	}

	@Test
	void 값이_없으면_구매_방식과_판매_조건을_그대로_둔다() {
		submit(visitWith(PurchaseMode.WALK_IN, "금·토만"));
		clock.advance(Duration.ofMinutes(1));
		submit(recheckWith(null, null));
		assertThat(row().get("purchase_mode")).isEqualTo("WALK_IN");
		assertThat(row().get("sale_note")).isEqualTo("금·토만");
	}

	@Test
	void 빈_문자열_판매_조건은_지운다() {
		submit(visitWith(PurchaseMode.WALK_IN, "금·토만"));
		clock.advance(Duration.ofMinutes(1));
		submit(recheckWith(null, "  "));
		assertThat(row().get("sale_note")).isNull();
		assertThat(row().get("purchase_mode")).isEqualTo("WALK_IN");
	}

	@Test
	void STALE로_숨긴_판매처도_확인하면서_구매_방식을_바꾼다() {
		submit(visitWith(PurchaseMode.WALK_IN, "예전"));
		clock.advance(Duration.ofMinutes(1));
		notFound();
		notFound();
		assertThat(row().get("hidden_reason")).isEqualTo("STALE");
		submit(recheckWith(PurchaseMode.RESERVATION, "새 조건"));
		assertThat(row().get("hidden_reason")).isNull();
		assertThat(row().get("purchase_mode")).isEqualTo("RESERVATION");
		assertThat(row().get("sale_note")).isEqualTo("새 조건");
	}

	@Test
	void 운영자가_내린_판매처도_확인하면서_구매_방식을_바꾼다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN'");
		submit(recheckWith(PurchaseMode.RESERVATION, "예약만"));
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
		assertThat(row().get("purchase_mode")).isEqualTo("RESERVATION");
		assertThat(row().get("sale_note")).isEqualTo("예약만");
	}

	@Test
	void 되살릴_때_구매_방식과_판매_조건을_바꾸고_없으면_그대로_둔다() {
		submit(visitWith(PurchaseMode.WALK_IN, "옛 조건"));
		clock.advance(Duration.ofMinutes(1));
		submit(entry(menu, CheckResult.ENDED));
		clock.advance(Duration.ofMinutes(1));
		submit(visitWith(null, null));
		assertThat(row().get("is_active")).isEqualTo(true);
		assertThat(row().get("purchase_mode")).isEqualTo("WALK_IN");
		assertThat(row().get("sale_note")).isEqualTo("옛 조건");
		clock.advance(Duration.ofMinutes(1));
		submit(entry(menu, CheckResult.ENDED));
		clock.advance(Duration.ofMinutes(1));
		submit(visitWith(PurchaseMode.DELIVERY_ONLY, " "));
		assertThat(row().get("purchase_mode")).isEqualTo("DELIVERY_ONLY");
		assertThat(row().get("sale_note")).isNull();
	}

	@Test
	void 판매_확인이_아니면_구매_방식과_판매_조건을_무시한다() {
		seedActive();
		jdbc.update("update store_menus set purchase_mode = 'WALK_IN', sale_note = '원래'");
		for (CheckResult result : List.of(CheckResult.NOT_FOUND, CheckResult.INCONCLUSIVE, CheckResult.ENDED)) {
			submit(new CheckEntry(menu, result, null, null, null, PurchaseMode.DELIVERY_ONLY, "바뀌면 안 됨", null));
			clock.advance(Duration.ofMinutes(1));
			assertThat(row().get("purchase_mode")).isEqualTo("WALK_IN");
			assertThat(row().get("sale_note")).isEqualTo("원래");
		}
	}

	Instant timeOf(String column) {
		return ((Timestamp) row().get(column)).toInstant();
	}

	LocalDate firstSeenOn() {
		return ((Date) row().get("first_seen_on")).toLocalDate();
	}

	@Test
	void 새_판매처의_최초_공개_시각은_등재_시각이다() {
		submit(visit(menu));
		assertThat(timeOf("first_published_at")).isEqualTo(T0);
		assertThat(timeOf("published_at")).isEqualTo(T0);
		assertThat(firstSeenOn()).isEqualTo(LocalDate.of(2026, 12, 21));
	}

	@Test
	void 판매를_재개해도_최초_공개_시각과_첫_확인일은_그대로다() {
		submit(visit(menu));
		clock.advance(Duration.ofMinutes(1));
		submit(entry(menu, CheckResult.ENDED));
		clock.advance(Duration.ofDays(10));
		Instant revivedAt = clock.instant();

		submit(visit(menu));

		assertThat(timeOf("published_at")).isEqualTo(revivedAt);
		assertThat(timeOf("first_published_at")).isEqualTo(T0);
		assertThat(firstSeenOn()).isEqualTo(LocalDate.of(2026, 12, 21));
	}

	@Test
	void 첫_확인일은_한국_날짜다() {
		clock.set(Instant.parse("2026-12-21T15:30:00Z"));
		submit(visit(menu));
		assertThat(((Date) row().get("first_seen_on")).toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 22));
	}

	@Test
	void 새_판매처에_근거가_없으면_EVIDENCE_REQUIRED() {
		assertThatThrownBy(() -> submit(entry(menu, CheckResult.FOUND)))
			.isInstanceOf(EvidenceRequiredException.class);
		assertThat(count(jdbc, "store_menus")).isZero();
	}

	@Test
	void 공개_게시물은_링크와_게시일이_필수다() {
		assertThatThrownBy(() -> submit(post(menu, "https://x.com/p/1", null)))
			.isInstanceOf(EvidenceRequiredException.class);
		assertThatThrownBy(() -> submit(post(menu, null, T0.minus(Duration.ofDays(1)))))
			.isInstanceOf(EvidenceRequiredException.class);
		assertThat(count(jdbc, "store_menus")).isZero();
	}

	// 화면은 게시일을 한국 자정으로 보낸다. T0는 한국 시각 2026-12-21 12:00.
	static Instant kstMidnight(String date) {
		return LocalDate.parse(date).atStartOfDay(ZoneId.of("Asia/Seoul")).toInstant();
	}

	@Test
	void 게시일이_31일_전이면_EVIDENCE_TOO_OLD() {
		assertThatThrownBy(() -> submit(post(menu, "https://x.com/p/1", T0.minus(Duration.ofDays(31)))))
			.isInstanceOf(EvidenceTooOldException.class);
		assertThatThrownBy(() -> submit(post(menu, "https://x.com/p/1", kstMidnight("2026-11-20"))))
			.isInstanceOf(EvidenceTooOldException.class);
		assertThat(count(jdbc, "store_menus")).isZero();
	}

	@Test
	void 게시일이_30일_전이면_등재된다() {
		submit(post(menu, "https://x.com/p/1", T0.minus(Duration.ofDays(30))));
		assertThat(row().get("source_type")).isEqualTo("PUBLIC_POST");
		assertThat(row().get("source_url")).isEqualTo("https://x.com/p/1");
	}

	@Test
	void 한국_자정으로_보낸_30일_전_게시일은_등재된다() {
		submit(post(menu, "https://x.com/p/1", kstMidnight("2026-11-21")));
		assertThat(row().get("source_type")).isEqualTo("PUBLIC_POST");
	}

	@Test
	void 오늘_늦은_시각의_게시일은_받아들인다() {
		submit(post(menu, "https://x.com/p/1", Instant.parse("2026-12-21T14:00:00Z")));
		assertThat(row().get("source_type")).isEqualTo("PUBLIC_POST");
	}

	@Test
	void 한국_날짜로_내일인_게시일은_VALIDATION_FAILED() {
		assertThatThrownBy(() -> submit(post(menu, "https://x.com/p/1", kstMidnight("2026-12-22"))))
			.isInstanceOf(InvalidSurveyException.class);
	}

	@Test
	void 게시일이_미래면_VALIDATION_FAILED() {
		assertThatThrownBy(() -> submit(post(menu, "https://x.com/p/1", T0.plus(Duration.ofDays(1)))))
			.isInstanceOf(InvalidSurveyException.class);
	}

	@Test
	void 두_번째_항목이_거부되면_첫_항목도_저장되지_않는다() {
		int second = menu(jdbc, "tanghulu", "STEADY");
		assertThatThrownBy(() -> submit(visit(menu), entry(second, CheckResult.FOUND)))
			.isInstanceOf(EvidenceRequiredException.class);
		assertThat(count(jdbc, "store_menus")).isZero();
		assertThat(count(jdbc, "menu_checks")).isZero();
		assertThat(jdbc.queryForObject("select last_checked_at from stores where id = ?", Instant.class, store))
			.isNull();
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 방문_확인은_링크_없이_등재된다() {
		submit(visit(menu));
		assertThat(row().get("source_type")).isEqualTo("VISIT");
		assertThat(row().get("source_url")).isNull();
	}

	@Test
	void 링크가_http가_아니면_VALIDATION_FAILED() {
		assertThatThrownBy(() -> submit(post(menu, "javascript:alert(1)", T0)))
			.isInstanceOf(InvalidSurveyException.class);
		assertThat(count(jdbc, "store_menus")).isZero();
		assertThat(count(jdbc, "menu_checks")).isZero();
	}

	@Test
	void 다시_확인하면_확인일만_갱신한다() {
		submit(post(menu, "https://x.com/p/1", T0.minus(Duration.ofDays(2))));
		Map<String, Object> first = row();
		clock.advance(Duration.ofHours(5));
		submit(entry(menu, CheckResult.FOUND));
		Map<String, Object> second = row();
		assertThat(((java.sql.Timestamp) second.get("last_verified_at")).toInstant())
			.isEqualTo(T0.plus(Duration.ofHours(5)));
		assertThat(second.get("last_verified_at")).isNotEqualTo(first.get("last_verified_at"));
		assertThat(second.get("first_seen_on")).isEqualTo(first.get("first_seen_on"));
		assertThat(second.get("source_url")).isEqualTo(first.get("source_url"));
		assertThat(second.get("published_at")).isEqualTo(first.get("published_at"));
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
	}

	@Test
	void 근거_미발견_한_번은_그대로_노출한다() {
		seedActive();
		notFound();
		assertThat(row().get("hidden_at")).isNull();
		assertThat(row().get("is_active")).isEqualTo(true);
	}

	@Test
	void 근거_미발견_연속_두_번이면_STALE로_숨긴다() {
		seedActive();
		notFound();
		notFound();
		assertThat(row().get("hidden_reason")).isEqualTo("STALE");
		assertThat(row().get("hidden_at")).isNotNull();
		assertThat(row().get("is_active")).isEqualTo(true);
	}

	@Test
	void 판단_불가는_연속_횟수에_영향을_주지_않는다() {
		seedActive();
		notFound();
		submit(entry(menu, CheckResult.INCONCLUSIVE));
		clock.advance(Duration.ofMinutes(1));
		notFound();
		assertThat(row().get("hidden_reason")).isEqualTo("STALE");
	}

	@Test
	void 판매_확인이_끼면_연속이_끊긴다() {
		seedActive();
		notFound();
		found();
		notFound();
		assertThat(row().get("hidden_at")).isNull();
	}

	@Test
	void STALE로_숨긴_판매처는_판매_확인으로_다시_올라온다() {
		seedActive();
		notFound();
		notFound();
		assertThat(row().get("hidden_reason")).isEqualTo("STALE");
		submit(entry(menu, CheckResult.FOUND));
		assertThat(row().get("hidden_at")).isNull();
		assertThat(row().get("hidden_reason")).isNull();
		assertThat(row().get("is_active")).isEqualTo(true);
	}

	@Test
	void 운영자가_내린_판매처는_판매_확인에도_숨김을_유지한다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN'");
		Instant before = ((java.sql.Timestamp) row().get("last_verified_at")).toInstant();
		submit(entry(menu, CheckResult.FOUND));
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
		assertThat(row().get("hidden_at")).isNotNull();
		assertThat(((java.sql.Timestamp) row().get("last_verified_at")).toInstant()).isAfter(before);
	}

	@Test
	void 운영자가_내린_판매처는_근거_미발견에도_STALE로_바뀌지_않는다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN'");
		notFound();
		notFound();
		notFound();
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
	}

	@Test
	void 판매_종료는_즉시_비활성으로_바꾼다() {
		seedActive();
		submit(entry(menu, CheckResult.ENDED));
		assertThat(row().get("is_active")).isEqualTo(false);
	}

	@Test
	void 종료한_판매처는_근거와_함께_되살린다() {
		seedActive();
		submit(entry(menu, CheckResult.ENDED));
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'STALE', ends_on = ?",
			Date.valueOf(LocalDate.of(2026, 12, 20)));
		Object firstSeen = row().get("first_seen_on");
		clock.advance(Duration.ofDays(3));
		submit(post(menu, "https://x.com/p/9", clock.instant().minus(Duration.ofDays(1))));
		Map<String, Object> r = row();
		assertThat(r.get("is_active")).isEqualTo(true);
		assertThat(r.get("hidden_at")).isNull();
		assertThat(r.get("hidden_reason")).isNull();
		assertThat(r.get("ends_on")).isNull();
		assertThat(r.get("source_type")).isEqualTo("PUBLIC_POST");
		assertThat(r.get("source_url")).isEqualTo("https://x.com/p/9");
		assertThat(((java.sql.Timestamp) r.get("published_at")).toInstant()).isEqualTo(clock.instant());
		assertThat(((java.sql.Timestamp) r.get("last_verified_at")).toInstant()).isEqualTo(clock.instant());
		assertThat(r.get("first_seen_on")).isEqualTo(firstSeen);
	}

	@Test
	void 운영자가_내린_판매처는_종료_후_되살려도_숨김을_유지한다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN'");
		submit(entry(menu, CheckResult.ENDED));
		clock.advance(Duration.ofMinutes(1));
		submit(post(menu, "https://x.com/p/9", clock.instant().minus(Duration.ofDays(1))));
		Map<String, Object> r = row();
		assertThat(r.get("is_active")).isEqualTo(true);
		assertThat(r.get("hidden_reason")).isEqualTo("ADMIN");
		assertThat(r.get("hidden_at")).isNotNull();
		assertThat(r.get("source_url")).isEqualTo("https://x.com/p/9");
		assertThat(((java.sql.Timestamp) r.get("last_verified_at")).toInstant()).isEqualTo(clock.instant());
	}

	@Test
	void STALE로_숨긴_판매처도_종료하면_비활성이고_숨김_사유가_남는다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'STALE'");
		submit(entry(menu, CheckResult.ENDED));
		assertThat(row().get("is_active")).isEqualTo(false);
		assertThat(row().get("hidden_reason")).isEqualTo("STALE");
	}

	@Test
	void 운영자가_내린_판매처도_종료하면_비활성이고_숨김_사유가_남는다() {
		seedActive();
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN'");
		submit(entry(menu, CheckResult.ENDED));
		assertThat(row().get("is_active")).isEqualTo(false);
		assertThat(row().get("hidden_reason")).isEqualTo("ADMIN");
	}

	@Test
	void 종료한_판매처를_근거_없이_되살리면_EVIDENCE_REQUIRED() {
		seedActive();
		submit(entry(menu, CheckResult.ENDED));
		assertThatThrownBy(() -> submit(entry(menu, CheckResult.FOUND)))
			.isInstanceOf(EvidenceRequiredException.class);
		assertThat(row().get("is_active")).isEqualTo(false);
	}

	@Test
	void 판매_관계가_없는_근거_미발견은_기록만_남긴다() {
		submit(entry(menu, CheckResult.NOT_FOUND));
		assertThat(count(jdbc, "store_menus")).isZero();
		assertThat(count(jdbc, "menu_checks")).isEqualTo(1);
	}

	@Test
	void 같은_조사를_두_번_제출하면_한_번만_기록한다() {
		UUID session = UUID.randomUUID();
		List<CheckEntry> entries = List.of(visit(menu));
		assertThat(service.submit(store, session, entries)).isEqualTo(new SurveyOutcome(false, 1, 0, true));
		assertThat(service.submit(store, session, entries)).isEqualTo(new SurveyOutcome(true, 0, 0, false));
		assertThat(count(jdbc, "menu_checks")).isEqualTo(1);
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
	}

	@Test
	void 같은_근거_미발견_조사를_두_번_제출해도_숨기지_않는다() {
		seedActive();
		UUID session = UUID.randomUUID();
		List<CheckEntry> entries = List.of(entry(menu, CheckResult.NOT_FOUND));
		service.submit(store, session, entries);
		clock.advance(Duration.ofMinutes(1));
		assertThat(service.submit(store, session, entries)).isEqualTo(new SurveyOutcome(true, 0, 0, false));
		assertThat(row().get("hidden_at")).isNull();
		assertThat(count(jdbc, "menu_checks")).isEqualTo(2);
	}

	@Test
	void 다른_매장의_조사_번호를_쓰면_CHECK_SESSION_CONFLICT() {
		UUID session = UUID.randomUUID();
		service.submit(store, session, List.of(visit(menu)));
		UUID other = independentStore(jdbc);
		assertThatThrownBy(() -> service.submit(other, session, List.of(visit(menu))))
			.isInstanceOf(CheckSessionConflictException.class);
		assertThat(count(jdbc, "menu_checks")).isEqualTo(1);
	}

	@Test
	void 없는_매장은_STORE_NOT_FOUND() {
		assertThatThrownBy(() -> service.submit(UUID.randomUUID(), UUID.randomUUID(), List.of(visit(menu))))
			.isInstanceOf(com.dessertpin.store.StoreNotFoundException.class);
	}

	@Test
	void 개인_매장이_아니면_STORE_NOT_SURVEYABLE() {
		UUID unknown = SurveyFixtures.store(jdbc, "UNKNOWN", "ACTIVE");
		UUID closed = SurveyFixtures.store(jdbc, "INDEPENDENT", "CLOSED");
		assertThatThrownBy(() -> service.submit(unknown, UUID.randomUUID(), List.of(visit(menu))))
			.isInstanceOf(StoreNotSurveyableException.class);
		assertThatThrownBy(() -> service.submit(closed, UUID.randomUUID(), List.of(visit(menu))))
			.isInstanceOf(StoreNotSurveyableException.class);
		assertThat(count(jdbc, "menu_checks")).isZero();
	}

	@Test
	void 보관된_메뉴가_섞이면_전체를_거부한다() {
		int archived = menu(jdbc, "old", "ARCHIVED");
		assertThatThrownBy(() -> submit(visit(menu), visit(archived)))
			.isInstanceOf(MenuNotTrackedException.class);
		assertThat(count(jdbc, "menu_checks")).isZero();
		assertThat(count(jdbc, "store_menus")).isZero();
		assertThat(jdbc.queryForObject("select last_checked_at from stores where id = ?", Object.class, store))
			.isNull();
	}

	@Test
	void 없는_메뉴는_MENU_NOT_TRACKED() {
		assertThatThrownBy(() -> submit(visit(9999))).isInstanceOf(MenuNotTrackedException.class);
	}

	@Test
	void 후보_메뉴도_조사할_수_있다() {
		int candidate = menu(jdbc, "cand", "CANDIDATE");
		submit(visit(candidate));
		assertThat(count(jdbc, "store_menus")).isEqualTo(1);
	}

	@Test
	void 같은_메뉴가_두_번_있으면_VALIDATION_FAILED() {
		assertThatThrownBy(() -> submit(visit(menu), entry(menu, CheckResult.NOT_FOUND)))
			.isInstanceOf(InvalidSurveyException.class);
		assertThat(count(jdbc, "menu_checks")).isZero();
	}

	@Test
	void 저장하면_매장의_조사일이_갱신된다() {
		submit(entry(menu, CheckResult.INCONCLUSIVE));
		Instant checked = jdbc.queryForObject("select last_checked_at from stores where id = ?", Instant.class,
			store);
		assertThat(checked).isEqualTo(T0);
	}

	@Test
	void 판매_관계가_바뀌면_재생성을_한_번_요청한다() {
		int second = menu(jdbc, "tanghulu", "STEADY");
		submit(visit(menu), visit(second));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku",
			"/menus/tanghulu");
	}

	@Test
	void 후보_메뉴의_페이지는_재생성_경로에_넣지_않는다() {
		int candidate = menu(jdbc, "cand", "CANDIDATE");
		submit(visit(menu), visit(candidate));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku");
	}

	@Test
	void 기록만_남긴_조사는_재생성을_요청하지_않는다() {
		submit(entry(menu, CheckResult.INCONCLUSIVE));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 거부된_조사는_재생성을_요청하지_않는다() {
		int archived = menu(jdbc, "old", "ARCHIVED");
		assertThatThrownBy(() -> submit(visit(menu), visit(archived))).isInstanceOf(MenuNotTrackedException.class);
		assertThat(revalidator.calls()).isEmpty();
	}

	Instant storeTime(String column) {
		Timestamp time = jdbc.queryForObject("select " + column + " from stores where id = ?", Timestamp.class, store);
		return time == null ? null : time.toInstant();
	}

	@Test
	void allMenusEnteredIsFullSurvey() {
		int second = menu(jdbc, "tanghulu", "STEADY");
		menu(jdbc, "old", "ARCHIVED");
		Instant partialAt = T0.minus(Duration.ofDays(3));
		jdbc.update("update stores set last_partial_checked_at = ? where id = ?", Timestamp.from(partialAt), store);

		SurveyOutcome outcome = submit(visit(menu), entry(second, CheckResult.INCONCLUSIVE));

		assertThat(outcome.fullSurvey()).isTrue();
		assertThat(storeTime("last_checked_at")).isEqualTo(T0);
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(partialAt);
	}

	@Test
	void someMenusEnteredIsPartial() {
		menu(jdbc, "tanghulu", "STEADY");

		SurveyOutcome outcome = submit(
				new CheckEntry(menu, CheckResult.FOUND, SourceType.VISIT, null, null, null, null, true));

		assertThat(outcome).isEqualTo(new SurveyOutcome(false, 1, 1, false));
		assertThat(storeTime("last_checked_at")).isNull();
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0);
		assertThat(count(jdbc, "menu_checks")).isEqualTo(1);
		assertThat(row().get("is_active")).isEqualTo(true);
		assertThat(count(jdbc, "menu_signals")).isEqualTo(1);
		assertThat(revalidator.calls()).hasSize(1);
	}

	@Test
	void partialSurveyKeepsPreviousFullSurveyTime() {
		submit(visit(menu));
		menu(jdbc, "tanghulu", "STEADY");
		clock.advance(Duration.ofDays(2));

		submit(entry(menu, CheckResult.FOUND));

		assertThat(storeTime("last_checked_at")).isEqualTo(T0);
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0.plus(Duration.ofDays(2)));
	}

	@Test
	void fullSurveyUsesServerMenuList() {
		int second = menu(jdbc, "tanghulu", "STEADY");
		List<CheckEntry> onScreen = List.of(visit(menu), visit(second));
		menu(jdbc, "added", "CANDIDATE");

		SurveyOutcome outcome = service.submit(store, UUID.randomUUID(), onScreen);

		assertThat(outcome.fullSurvey()).isFalse();
		assertThat(storeTime("last_checked_at")).isNull();
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0);
	}

	@Test
	void resendChangesNothing() {
		UUID session = UUID.randomUUID();
		int second = menu(jdbc, "tanghulu", "STEADY");
		service.submit(store, session, List.of(visit(menu)));
		clock.advance(Duration.ofDays(1));

		SurveyOutcome outcome = service.submit(store, session, List.of(visit(menu), visit(second)));

		assertThat(outcome).isEqualTo(new SurveyOutcome(true, 0, 0, false));
		assertThat(storeTime("last_checked_at")).isNull();
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0);
	}

	/** 매장을 먼저 읽어 둔 트랜잭션이, 그 사이 커밋된 다른 저장 뒤에 이어서 저장하는 상황을 만든다. */
	void submitAfterConcurrentSave(List<CheckEntry> concurrent, List<CheckEntry> late) {
		TransactionTemplate outer = new TransactionTemplate(transactionManager);
		TransactionTemplate inner = new TransactionTemplate(transactionManager);
		inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		outer.executeWithoutResult(status -> {
			stores.findById(store).orElseThrow();
			inner.executeWithoutResult(s -> service.submit(store, UUID.randomUUID(), concurrent));
			service.submit(store, UUID.randomUUID(), late);
		});
	}

	@Test
	void partialSaveDoesNotUndoConcurrentFullSurvey() {
		int second = menu(jdbc, "tanghulu", "STEADY");
		jdbc.update("update stores set last_checked_at = ? where id = ?",
				Timestamp.from(T0.minus(Duration.ofDays(10))), store);

		submitAfterConcurrentSave(List.of(visit(menu), visit(second)), List.of(entry(menu, CheckResult.FOUND)));

		assertThat(storeTime("last_checked_at")).isEqualTo(T0);
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0);
	}

	@Test
	void fullSaveDoesNotUndoConcurrentPartialSurvey() {
		int second = menu(jdbc, "tanghulu", "STEADY");

		submitAfterConcurrentSave(List.of(visit(menu)), List.of(visit(menu), visit(second)));

		assertThat(storeTime("last_checked_at")).isEqualTo(T0);
		assertThat(storeTime("last_partial_checked_at")).isEqualTo(T0);
	}
}
