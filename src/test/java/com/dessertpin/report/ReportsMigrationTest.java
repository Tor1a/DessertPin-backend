package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
}
