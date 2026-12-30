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
import com.dessertpin.survey.PurchaseMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuPlacesApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	int sinjung;
	int sangdong;
	int meringue;

	@BeforeEach
	void setUp() {
		DbCleaner.clean(jdbc);
		sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.503, 126.776);
		sangdong = PublicFixtures.area(jdbc, "sangdong", "상동", 37.505, 126.753);
		meringue = PublicFixtures.menu(jdbc, "meringue", "머랭", "TRENDING");
	}

	private ResultActions places(String slug) throws Exception {
		return mvc.perform(get("/api/public/menus/{slug}/places", slug));
	}

	private UUID store(String name, int... areaIds) {
		return PublicFixtures.publicStore(jdbc, name, 37.5, 126.7, areaIds);
	}

	private UUID sell(UUID storeId, String displayName, String publishedAgo) {
		return PublicFixtures.sell(jdbc, storeId, meringue, displayName, publishedAgo);
	}

	@Test
	void 같은_매장의_여러_줄은_한_매장으로_묶고_상권마다_매장_수를_센다() throws Exception {
		UUID a = store("가게A", sinjung, sangdong);
		UUID strawberry = sell(a, "딸기 머랭롤", "1 day");
		jdbc.update("update store_menus set price = 6500 where id = ?", strawberry);
		sell(a, "바나나 머랭", "1 day");
		sell(a, null, "1 day");
		sell(store("가게B", sinjung), null, "2 days");

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(2))
				.andExpect(jsonPath("$.stores[0].storeId").value(a.toString()))
				.andExpect(jsonPath("$.stores[0].offerings.length()").value(3))
				.andExpect(jsonPath("$.stores[0].offerings[0].displayName").value(nullValue()))
				.andExpect(jsonPath("$.stores[0].offerings[0].price").value(nullValue()))
				.andExpect(jsonPath("$.stores[0].offerings[1].displayName").value("딸기 머랭롤"))
				.andExpect(jsonPath("$.stores[0].offerings[1].price").value(6500))
				.andExpect(jsonPath("$.stores[0].offerings[2].displayName").value("바나나 머랭"))
				.andExpect(jsonPath("$.stores[0].areas.length()").value(2))
				.andExpect(jsonPath("$.stores[0].areas[0].slug").value("sangdong"))
				.andExpect(jsonPath("$.stores[0].areas[1].name").value("신중동"))
				.andExpect(jsonPath("$.areas.length()").value(2))
				.andExpect(jsonPath("$.areas[0].slug").value("sangdong"))
				.andExpect(jsonPath("$.areas[0].name").value("상동"))
				.andExpect(jsonPath("$.areas[0].storeCount").value(1))
				.andExpect(jsonPath("$.areas[1].slug").value("sinjung"))
				.andExpect(jsonPath("$.areas[1].name").value("신중동"))
				.andExpect(jsonPath("$.areas[1].storeCount").value(2));
	}

	@Test
	void 상권_한글_이름은_가나다순이다() throws Exception {
		int ha = PublicFixtures.area(jdbc, "ha", "하", 37.5, 126.7);
		int ganadara = PublicFixtures.area(jdbc, "ganadara", "가나다라", 37.5, 126.7);
		sell(store("가게A", ha, ganadara), null, "1 day");

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores[0].areas[0].name").value("가나다라"))
				.andExpect(jsonPath("$.stores[0].areas[1].name").value("하"))
				.andExpect(jsonPath("$.areas[0].name").value("가나다라"))
				.andExpect(jsonPath("$.areas[1].name").value("하"));
	}

	@Test
	void 매장_단위_날짜는_줄_중_가장_최근_공개와_확인_가장_이른_최초_확인이다() throws Exception {
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		LocalDate today = LocalDate.now();
		UUID a = store("가게A", sinjung);
		UUID first = sell(a, null, "1 day");
		UUID second = sell(a, "딸기", "1 day");
		UUID third = sell(a, "초코", "1 day");
		dates(first, now.minus(5, ChronoUnit.DAYS), now.minus(3, ChronoUnit.DAYS), today.minusDays(12));
		dates(second, now.minus(1, ChronoUnit.DAYS), now, today.minusDays(2));
		dates(third, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS), null);

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores[0].publishedAt").value(now.minus(1, ChronoUnit.DAYS).toString()))
				.andExpect(jsonPath("$.stores[0].lastVerifiedAt").value(now.toString()))
				.andExpect(jsonPath("$.stores[0].firstSeenOn").value(today.minusDays(12).toString()));
	}

	private void dates(UUID storeMenuId, Instant publishedAt, Instant lastVerifiedAt, LocalDate firstSeenOn) {
		jdbc.update("update store_menus set published_at = ?, last_verified_at = ?, first_seen_on = ? where id = ?",
				publishedAt.atOffset(ZoneOffset.UTC), lastVerifiedAt.atOffset(ZoneOffset.UTC), firstSeenOn,
				storeMenuId);
	}

	@Test
	void 최초_확인일이_모두_없으면_null이다() throws Exception {
		UUID row = sell(store("가게A", sinjung), null, "1 day");
		jdbc.update("update store_menus set first_seen_on = null where id = ?", row);

		places("meringue").andExpect(jsonPath("$.stores[0].firstSeenOn").value(nullValue()));
	}

	@Test
	void 상권마다_가장_최근_최초_확인일을_준다() throws Exception {
		UUID early = sell(store("가게A", sinjung), null, "1 day");
		UUID late = sell(store("가게B", sinjung), null, "1 day");
		UUID unknown = sell(store("가게C", sinjung, sangdong), null, "1 day");
		jdbc.update("update store_menus set first_seen_on = '2026-12-01' where id = ?", early);
		jdbc.update("update store_menus set first_seen_on = '2026-12-20' where id = ?", late);
		jdbc.update("update store_menus set first_seen_on = null where id = ?", unknown);

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.areas[0].slug").value("sangdong"))
				.andExpect(jsonPath("$.areas[0]", org.hamcrest.Matchers.hasKey("latestFirstSeenOn")))
				.andExpect(jsonPath("$.areas[0].latestFirstSeenOn").value(nullValue()))
				.andExpect(jsonPath("$.areas[1].slug").value("sinjung"))
				.andExpect(jsonPath("$.areas[1].latestFirstSeenOn").value("2026-12-20"));
	}

	@Test
	void 최근_공개_순이고_같으면_이름순이며_거리는_없다() throws Exception {
		UUID old = store("가", sinjung);
		UUID sameLater = store("다", sinjung);
		UUID sameEarlier = store("나", sinjung);
		sell(old, null, "3 days");
		UUID later = sell(sameLater, null, "1 day");
		UUID earlier = sell(sameEarlier, null, "1 day");
		jdbc.update("update store_menus set published_at = date_trunc('day', now()) - interval '1 day' where id in (?, ?)",
				later, earlier);

		places("meringue").andExpect(jsonPath("$.stores[0].name").value("나"))
				.andExpect(jsonPath("$.stores[1].name").value("다"))
				.andExpect(jsonPath("$.stores[2].name").value("가"))
				.andExpect(jsonPath("$.stores[0].distanceMeters").value(nullValue()))
				.andExpect(jsonPath("$.stores[1].distanceMeters").value(nullValue()))
				.andExpect(jsonPath("$.stores[2].distanceMeters").value(nullValue()));
	}

	@Test
	void 매장_정보와_판매_조건을_담고_비공개_자료의_링크는_내보내지_않는다() throws Exception {
		UUID a = store("가게A", sinjung);
		jdbc.update("update stores set instagram_handle = 'shop_a' where id = ?", a);
		UUID owner = sell(a, null, "1 day");
		jdbc.update("""
				update store_menus set source_type = 'OWNER_SUBMISSION', source_url = 'https://private/1',
				  purchase_mode = 'RESERVATION', sale_note = '금·토만' where id = ?
				""", owner);
		UUID post = sell(a, "딸기", "1 day");
		jdbc.update("update store_menus set source_url = 'https://post/public' where id = ?", post);

		places("meringue").andExpect(jsonPath("$.stores[0].name").value("가게A"))
				.andExpect(jsonPath("$.stores[0].address").value("서울 가게A"))
				.andExpect(jsonPath("$.stores[0].lat").value(37.5))
				.andExpect(jsonPath("$.stores[0].lng").value(126.7))
				.andExpect(jsonPath("$.stores[0].instagramHandle").value("shop_a"))
				.andExpect(jsonPath("$.stores[0].offerings[0].sourceUrl").value(nullValue()))
				.andExpect(jsonPath("$.stores[0].offerings[0].purchaseMode").value("RESERVATION"))
				.andExpect(jsonPath("$.stores[0].offerings[0].saleNote").value("금·토만"))
				.andExpect(jsonPath("$.stores[0].offerings[1].sourceUrl").value("https://post/public"));
	}

	@Test
	void 공개_조건_밖의_매장과_줄은_목록과_상권_수에서_빠진다() throws Exception {
		sell(store("공개", sinjung), null, "1 day");
		UUID unpublished = store("미공개", sinjung, sangdong);
		jdbc.update("update stores set is_published = false where id = ?", unpublished);
		sell(unpublished, null, "1 day");
		UUID chain = store("편의점", sinjung, sangdong);
		jdbc.update("update stores set store_type = 'CONVENIENCE' where id = ?", chain);
		sell(chain, null, "1 day");
		UUID hidden = sell(store("내림", sangdong), null, "1 day");
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'ADMIN' where id = ?", hidden);
		UUID ended = sell(store("종료", sangdong), null, "1 day");
		jdbc.update("update store_menus set is_active = false where id = ?", ended);

		places("meringue").andExpect(jsonPath("$.stores.length()").value(1))
				.andExpect(jsonPath("$.stores[0].name").value("공개"))
				.andExpect(jsonPath("$.areas.length()").value(1))
				.andExpect(jsonPath("$.areas[0].slug").value("sinjung"))
				.andExpect(jsonPath("$.areas[0].storeCount").value(1));
	}

	@Test
	void 상권이_없는_매장도_목록에_나온다() throws Exception {
		sell(store("외딴집"), null, "1 day");

		places("meringue").andExpect(jsonPath("$.stores[0].areas.length()").value(0))
				.andExpect(jsonPath("$.areas.length()").value(0));
	}

	@Test
	void 체인_지점은_개인_매장처럼_목록에_나온다() throws Exception {
		UUID chain = store("체인 성수점", sinjung);
		jdbc.update("update stores set store_type = 'CHAIN' where id = ?", chain);
		sell(chain, null, "1 day");

		places("meringue").andExpect(jsonPath("$.stores[*].name", contains("체인 성수점")))
				.andExpect(jsonPath("$.areas[0].storeCount").value(1));
	}

	@Test
	void 체인_안내는_최근_확인일_순이고_같으면_브랜드_이름순이다() throws Exception {
		PublicFixtures.chainNote(jdbc, meringue, "가마트", "https://chain/old", LocalDate.of(2026, 12, 1));
		PublicFixtures.chainNote(jdbc, meringue, "다편의점", "https://chain/c", LocalDate.of(2026, 12, 18));
		PublicFixtures.chainNote(jdbc, meringue, "나카페", "https://chain/b", LocalDate.of(2026, 12, 18));

		places("meringue").andExpect(jsonPath("$.chainNotes.length()").value(3))
				.andExpect(jsonPath("$.chainNotes[0].brandName").value("나카페"))
				.andExpect(jsonPath("$.chainNotes[0].sourceUrl").value("https://chain/b"))
				.andExpect(jsonPath("$.chainNotes[0].checkedOn").value("2026-12-18"))
				.andExpect(jsonPath("$.chainNotes[1].brandName").value("다편의점"))
				.andExpect(jsonPath("$.chainNotes[2].brandName").value("가마트"));
	}

	@Test
	void 보관_메뉴는_200이지만_매장이_없다() throws Exception {
		sell(store("가게A", sinjung), null, "1 day");
		jdbc.update("update menus set status = 'ARCHIVED' where id = ?", meringue);

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores.length()").value(0))
				.andExpect(jsonPath("$.areas.length()").value(0));
	}

	@Test
	void 후보_메뉴와_없는_메뉴는_404다() throws Exception {
		PublicFixtures.menu(jdbc, "candidate", "후보", "CANDIDATE");

		for (String slug : List.of("candidate", "none")) {
			places(slug).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("MENU_NOT_FOUND"));
		}
	}

	@Test
	void 중심_좌표를_주면_거리를_미터_정수로_담는다() {
		OfferingRow row = new OfferingRow(UUID.randomUUID(), "가게A", "주소", 37.5665, 126.9780, null, null, null, null,
				PurchaseMode.UNKNOWN, null, null, null, Instant.now(), Instant.now());

		assertThat(PlaceService.toStores(List.of(row), Map.of(), 37.5665, 126.9880))
				.singleElement()
				.satisfies(s -> assertThat(s.distanceMeters())
						.isEqualTo((int) Math.round(Haversine.meters(37.5665, 126.9880, 37.5665, 126.9780))));
	}

	@Test
	void 공개_매장에_예약_주문_링크를_싣는다() throws Exception {
		UUID a = store("가게A", sinjung);
		sell(a, null, "1 day");
		sell(store("가게B", sinjung), null, "2 days");
		jdbc.update("update stores set order_url = 'https://a.example/1' where id = ?", a);

		places("meringue").andExpect(status().isOk())
				.andExpect(jsonPath("$.stores[0].orderUrl").value("https://a.example/1"))
				.andExpect(jsonPath("$.stores[1]", org.hamcrest.Matchers.hasKey("orderUrl")))
				.andExpect(jsonPath("$.stores[1].orderUrl").value(nullValue()));
	}
}
