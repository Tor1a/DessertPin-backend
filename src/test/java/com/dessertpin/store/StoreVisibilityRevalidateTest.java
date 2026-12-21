package com.dessertpin.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.store.dto.UpdateStoreRequest;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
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

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
		store = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published)
			values ('가게', '서울', 37.5, 126.8, 'INDEPENDENT', 'ACTIVE', true) returning id
			""", UUID.class);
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
		return new UpdateStoreRequest(name, null, null, null, null, type, null, status, published, null);
	}

	@Test
	void 공개_매장을_비공개로_바꾸면_그_매장의_메뉴_페이지를_재생성한다() {
		sells("dujjonku", "TRENDING");
		sells("cand", "CANDIDATE");
		service.update(store, patch(null, null, null, false));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).containsExactlyInAnyOrder("/", "/menus/dujjonku");
	}

	@Test
	void 유형이나_영업_상태가_바뀌어도_재생성한다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch(null, StoreType.CHAIN, null, null));
		assertThat(revalidator.calls()).hasSize(1);
		revalidator.reset();
		service.update(store, patch(null, null, StoreStatus.CLOSED, null));
		assertThat(revalidator.calls()).hasSize(1);
	}

	@Test
	void 판매_관계가_없는_매장은_재생성을_요청하지_않는다() {
		service.update(store, patch(null, null, null, false));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 이름만_바꾸면_재생성을_요청하지_않는다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch("새 이름", null, null, null));
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 같은_값으로_보내면_재생성을_요청하지_않는다() {
		sells("dujjonku", "TRENDING");
		service.update(store, patch(null, StoreType.INDEPENDENT, StoreStatus.ACTIVE, true));
		assertThat(revalidator.calls()).isEmpty();
	}
}
