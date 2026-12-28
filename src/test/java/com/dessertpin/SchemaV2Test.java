package com.dessertpin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class SchemaV2Test extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void 비우기() {
		DbCleaner.clean(jdbc);
	}

	private UUID 매장(String licenseSource, String licenseNo) {
		return jdbc.queryForObject(
			"insert into stores (name, address, lat, lng, license_source, license_no) "
				+ "values ('매장', '서울', 37.5, 127.0, ?, ?) returning id",
			UUID.class, licenseSource, licenseNo);
	}

	private int 메뉴() {
		return jdbc.queryForObject(
			"insert into menus (slug, name) values ('m', 'm') returning id", Integer.class);
	}

	@Test
	void 최초_공개_시각_열이_있다() {
		assertThat(jdbc.queryForList("select table_name from information_schema.columns "
				+ "where column_name = 'first_published_at' and data_type = 'timestamp with time zone'", String.class))
			.contains("store_menus", "menus");
	}

	@Test
	void 인허가_출처와_번호는_함께_있어야_한다() {
		assertThatThrownBy(() -> 매장("BAKERY", null))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 인허가_키가_없는_매장은_여러_개_들어간다() {
		assertThatCode(() -> {
			매장(null, null);
			매장(null, null);
		}).doesNotThrowAnyException();
	}

	@Test
	void 같은_인허가_키는_한_번만_들어간다() {
		매장("BAKERY", "1");
		assertThatThrownBy(() -> 매장("BAKERY", "1"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 공개_게시물_근거는_링크와_게시일이_필수다() {
		UUID store = 매장(null, null);
		int menu = 메뉴();
		assertThatThrownBy(() -> jdbc.update(
			"insert into store_menus (store_id, menu_id, source_type, source_url, source_published_at) "
				+ "values (?, ?, 'PUBLIC_POST', 'https://x', NULL)", store, menu))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 숨김_시각과_사유는_함께_있어야_한다() {
		UUID store = 매장(null, null);
		int menu = 메뉴();
		assertThatThrownBy(() -> jdbc.update(
			"insert into store_menus (store_id, menu_id, source_type, hidden_at) "
				+ "values (?, ?, 'VISIT', now())", store, menu))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 기본_행은_매장과_메뉴마다_하나다() {
		UUID store = 매장(null, null);
		int menu = 메뉴();
		String sql = "insert into store_menus (store_id, menu_id, source_type) values (?, ?, 'VISIT')";
		jdbc.update(sql, store, menu);
		assertThatThrownBy(() -> jdbc.update(sql, store, menu))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 공급_신호는_원출처가_필수다() {
		int menu = 메뉴();
		assertThatThrownBy(() -> jdbc.update(
			"insert into menu_signals (menu_id, signal_type, source_key, observed_at) "
				+ "values (?, 'SUPPLY', NULL, now())", menu))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 같은_조사에서_같은_메뉴는_한_번만_기록된다() {
		UUID store = 매장(null, null);
		int menu = 메뉴();
		UUID session = UUID.randomUUID();
		String sql = "insert into menu_checks (check_session_id, store_id, menu_id, result) "
			+ "values (?, ?, ?, 'FOUND')";
		jdbc.update(sql, session, store, menu);
		assertThatThrownBy(() -> jdbc.update(sql, session, store, menu))
			.isInstanceOf(DataIntegrityViolationException.class);
	}
}
