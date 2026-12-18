package com.dessertpin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class SchemaTest extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void flyway가_menus_테이블을_만든다() {
		Integer count = jdbc.queryForObject(
			"select count(*) from information_schema.tables where table_name = 'menus'", Integer.class);
		assertThat(count).isEqualTo(1);
	}

	@Test
	void 상태값이_CHECK에_없으면_거부한다() {
		assertThatThrownBy(() -> jdbc.update(
			"insert into menus (slug, name, status) values ('a', 'a', 'WRONG')"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}
}
