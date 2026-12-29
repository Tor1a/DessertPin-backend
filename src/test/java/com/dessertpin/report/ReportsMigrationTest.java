package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 빈 테스트 DB에는 V16이 이미 돌았으므로, 옛 표를 흉내 내고 V16을 다시 실행해 본다. 트랜잭션과 함께 되돌린다. */
@Transactional
class ReportsMigrationTest extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void abortsWhenOldReportsTableHasRows() throws IOException {
		jdbc.execute("drop table store_rechecks, reports");
		jdbc.execute("create table reports (id int)");
		jdbc.execute("insert into reports values (1)");
		String migration = new ClassPathResource("db/migration/V16__reports.sql")
				.getContentAsString(StandardCharsets.UTF_8);

		assertThatThrownBy(() -> jdbc.execute(migration)).hasMessageContaining("V16을 적용할 수 없다");
	}

	@Test
	void reportWithoutStoreOrNameIsRejected() {
		int menu = jdbc.queryForObject(
				"insert into menus(slug, name, status) values ('m16', 'm16', 'CANDIDATE') returning id", Integer.class);

		assertThatThrownBy(() -> jdbc.update(
				"insert into reports(kind, menu_id, visitor_id) values ('NEW_STORE', ?, gen_random_uuid())", menu))
				.hasMessageContaining("violates check constraint");
	}

	@Test
	void changeFieldRequiredForChangeKind() {
		int menu = menu("v18-a");
		assertThatCode(() -> report(menu, "CHANGE", "PRICE")).doesNotThrowAnyException();

		assertThatThrownBy(() -> report(menu, "CHANGE", null)).hasMessageContaining("violates check constraint");
	}

	@Test
	void changeFieldOnlyForChangeKind() {
		assertThatThrownBy(() -> report(menu("v18-b"), "ENDED", "PRICE"))
				.hasMessageContaining("violates check constraint");
	}

	@Test
	void unknownChangeFieldIsRejected() {
		assertThatThrownBy(() -> report(menu("v18-c"), "CHANGE", "NAME"))
				.hasMessageContaining("violates check constraint");
	}

	@Test
	void rechecksAcceptChangeKind() {
		int menu = menu("v18-d");
		UUID store = PublicFixtures.publicStore(jdbc, "v18", 37.5, 126.8);

		assertThatCode(() -> jdbc.update(
				"insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, now(), 'CHANGE')",
				store, menu)).doesNotThrowAnyException();
	}

	private int menu(String slug) {
		return jdbc.queryForObject("insert into menus(slug, name, status) values (?, ?, 'CANDIDATE') returning id",
				Integer.class, slug, slug);
	}

	private void report(int menu, String kind, String changeField) {
		jdbc.update("insert into reports(kind, change_field, menu_id, store_name, visitor_id) "
				+ "values (?, ?, ?, 'x', gen_random_uuid())", kind, changeField, menu);
	}
}
