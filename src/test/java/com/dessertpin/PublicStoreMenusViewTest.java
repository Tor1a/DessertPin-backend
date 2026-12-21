package com.dessertpin;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class PublicStoreMenusViewTest extends IntegrationTest {

	private static final String 한국_오늘 = "(now() AT TIME ZONE 'Asia/Seoul')::date";

	@Autowired
	JdbcTemplate jdbc;

	private UUID storeId;
	private UUID storeMenuId;
	private int menuId;

	@BeforeEach
	void 기준_행_넣기() {
		DbCleaner.clean(jdbc);
		storeId = jdbc.queryForObject(
			"insert into stores (name, address, lat, lng, is_published, status, store_type) "
				+ "values ('매장', '서울', 37.5, 127.0, true, 'ACTIVE', 'INDEPENDENT') returning id",
			UUID.class);
		menuId = jdbc.queryForObject(
			"insert into menus (slug, name, status) values ('m', 'm', 'TRENDING') returning id",
			Integer.class);
		storeMenuId = jdbc.queryForObject(
			"insert into store_menus (store_id, menu_id, source_type, source_url, source_published_at, "
				+ "is_active, last_verified_at, published_at) "
				+ "values (?, ?, 'PUBLIC_POST', 'https://post', now() - interval '1 day', "
				+ "true, now(), now() - interval '1 minute') returning id",
			UUID.class, storeId, menuId);
	}

	private int 보이는_수() {
		return jdbc.queryForObject("select count(*) from public_store_menus", Integer.class);
	}

	@Test
	void 기준_행은_보인다() {
		assertThat(보이는_수()).isEqualTo(1);
	}

	@Test
	void 비공개_매장은_보이지_않는다() {
		jdbc.update("update stores set is_published = false");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 유형이_확인되지_않은_매장은_보이지_않는다() {
		jdbc.update("update stores set store_type = 'UNKNOWN'");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 폐업_매장은_보이지_않는다() {
		jdbc.update("update stores set status = 'CLOSED'");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 후보_메뉴는_보이지_않는다() {
		jdbc.update("update menus set status = 'CANDIDATE'");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 종료된_판매는_보이지_않는다() {
		jdbc.update("update store_menus set is_active = false");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 숨긴_판매는_보이지_않는다() {
		jdbc.update("update store_menus set hidden_at = now(), hidden_reason = 'STALE'");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 미검증_판매는_보이지_않는다() {
		jdbc.update("update store_menus set last_verified_at = NULL");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 종료일이_지난_판매는_보이지_않는다() {
		jdbc.update("update store_menus set ends_on = " + 한국_오늘 + " - 1");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 시작일_전의_판매는_보이지_않는다() {
		jdbc.update("update store_menus set starts_on = " + 한국_오늘 + " + 1");
		assertThat(보이는_수()).isZero();
	}

	@Test
	void 점주_제출_근거의_링크는_내보내지_않는다() {
		jdbc.update("update store_menus set source_type = 'OWNER_SUBMISSION'");
		assertThat(보이는_수()).isEqualTo(1);
		String url = jdbc.queryForObject(
			"select source_url from public_store_menus where store_menu_id = ?", String.class, storeMenuId);
		assertThat(url).isNull();
	}
}
