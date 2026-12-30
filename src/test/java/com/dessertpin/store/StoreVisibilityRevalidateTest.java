package com.dessertpin.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.store.dto.UpdateStoreRequest;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class StoreVisibilityRevalidateTest extends IntegrationTest {

	@Autowired
	StoreService service;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	UUID store;
	int sinjung;
	int sangdong;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		sinjung = PublicFixtures.area(jdbc, "sinjung", "신중동", 37.50, 126.76);
		sangdong = PublicFixtures.area(jdbc, "sangdong", "상동", 37.50, 126.75);
		store = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', '서울', 37.5, 126.8, 'INDEPENDENT', 'ACTIVE', true) returning id
			""", UUID.class);
		jdbc.update("insert into store_areas(store_id, area_id) values (?, ?)", store, sinjung);
	}

	void sells(String slug, String status) {
		int menuId = jdbc.queryForObject("insert into menus(slug, name, status) values (?, ?, ?) returning id",
			Integer.class, slug, slug + "-이름", status);
		jdbc.update("""
			insert into store_menus(store_id, menu_id, source_type, first_seen_on, last_verified_at, published_at)
			values (?, ?, 'VISIT', current_date, now(), now())
			""", store, menuId);
	}

	UpdateStoreRequest patch(String name, StoreType type, StoreStatus status, Boolean published) {
		return new UpdateStoreRequest(name, null, null, null, null, null, type, null, status, published, null);
	}

	UpdateStoreRequest display(String address, Double lat, Double lng, String instagram, List<Integer> areaIds) {
		return new UpdateStoreRequest(null, address, lat, lng, instagram, null, null, null, null, null, areaIds);
	}

	@Test
	void 공개_매장을_비공개로_바꾸면_그_매장의_메뉴_페이지와_상권_페이지를_재생성한다() {
		sells("dujjonku", "TRENDING");
		sells("cand", "CANDIDATE");
		service.update(store, patch(null, null, null, false));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku",
			"/sinjung/dujjonku");
	}

	@Test
	void 유형이나_영업_상태가_바뀌어도_재생성한다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch(null, StoreType.CONVENIENCE, null, null));
		assertThat(revalidator.calls()).hasSize(1);
		revalidator.reset();
		service.update(store, patch(null, null, StoreStatus.CLOSED, null));
		assertThat(revalidator.calls()).hasSize(1);
	}

	@Test
	void 판매_관계가_없는_매장은_재생성을_요청하지_않는다() {
		service.update(store, patch(null, null, null, false));
		service.update(store, patch("새 이름", null, null, null));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 이름을_바꾸면_재생성한다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch("새 이름", null, null, null));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/sinjung/dujjonku");
	}

	@Test
	void 주소나_좌표나_인스타를_바꿔도_재생성한다() {
		sells("dujjonku", "TRENDING");
		service.update(store, display("부천", null, null, null, null));
		service.update(store, display(null, 37.6, null, null, null));
		service.update(store, display(null, null, 126.9, null, null));
		service.update(store, display(null, null, null, "shop.cake", null));
		service.update(store, display(null, null, null, "", null));
		assertThat(revalidator.calls()).hasSize(5);
	}

	@Test
	void 상권을_바꾸면_이전과_새_상권_페이지를_한_번에_재생성한다() {
		sells("dujjonku", "TRENDING");
		service.update(store, display(null, null, null, null, List.of(sangdong)));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/sinjung/dujjonku", "/sangdong/dujjonku");
	}

	@Test
	void 같은_값으로_보내면_재생성을_요청하지_않는다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch("가게", StoreType.INDEPENDENT, StoreStatus.ACTIVE, true));
		service.update(store, display("서울", 37.5, 126.8, "", List.of(sinjung)));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 조사_주기만_바꾸면_재생성을_요청하지_않는다() {
		sells("dujjonku", "TRENDING");
		service.update(store, new UpdateStoreRequest(null, null, null, null, null, null, null, CheckTier.MONTHLY, null,
			null, null));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 공개_매장의_예약_주문_링크가_바뀌면_재생성한다() {
		sells("dujjonku", "TRENDING");
		UpdateStoreRequest link = new UpdateStoreRequest(null, null, null, null, null, "https://a.example/1", null,
			null, null, null, null);
		service.update(store, link);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/menus/dujjonku", "/sinjung/dujjonku");
		service.update(store, link);
		assertThat(revalidator.calls()).hasSize(1);
		service.update(store, new UpdateStoreRequest(null, null, null, null, null, "", null, null, null, null,
			null));
		assertThat(revalidator.calls()).hasSize(2);
	}
}
