package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class DiscoverySchemaTest extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DiscoveryTermRepository terms;

	@BeforeEach
	void 비우기() {
		DbCleaner.clean(jdbc);
	}

	private long 단어(String term) {
		return jdbc.queryForObject(
			"insert into discovery_terms (term, first_seen_date) values (?, current_date) returning id",
			Long.class, term);
	}

	@Test
	void 분류_값이_허용_목록_밖이면_거부한다() {
		assertThatThrownBy(() -> jdbc.update(
			"insert into discovery_terms (term, first_seen_date, classification) values ('a', current_date, 'X')"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 같은_단어는_두_번_넣을_수_없다() {
		단어("머랭롤");
		assertThatThrownBy(() -> 단어("머랭롤")).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 메뉴를_지우면_연결이_비워진다() {
		int menuId = jdbc.queryForObject("insert into menus (slug, name) values ('m', 'm') returning id", Integer.class);
		long id = 단어("머랭롤");
		jdbc.update("update discovery_terms set menu_id = ? where id = ?", menuId, id);

		jdbc.update("delete from menus where id = ?", menuId);

		assertThat(jdbc.queryForObject("select menu_id from discovery_terms where id = ?", Integer.class, id)).isNull();
	}

	@Test
	void 단어를_지우면_일별_건수도_지워진다() {
		long id = 단어("머랭롤");
		jdbc.update("insert into discovery_term_daily (term_id, post_date, post_count) values (?, current_date, 3)", id);

		jdbc.update("delete from discovery_terms where id = ?", id);

		assertThat(jdbc.queryForObject("select count(*) from discovery_term_daily", Integer.class)).isZero();
	}

	@Test
	void 제목_예시를_배열로_저장하고_읽는다() {
		DiscoveryTerm t = DiscoveryTerm.of("머랭롤", LocalDate.of(2026, 12, 22));
		t.getExampleTitles().add("딸기 머랭롤");
		long id = terms.saveAndFlush(t).getId();

		assertThat(terms.findById(id).orElseThrow().getExampleTitles()).containsExactly("딸기 머랭롤");
	}

	@Test
	void 결정은_한_번만_할_수_있다() {
		DiscoveryTerm t = DiscoveryTerm.of("머랭롤", LocalDate.of(2026, 12, 22));
		t.decide(Decision.DISMISSED, null, Instant.now());

		assertThat(t.getDecision()).isEqualTo(Decision.DISMISSED);
		assertThatThrownBy(() -> t.decide(Decision.REGISTERED, 1, Instant.now()))
			.isInstanceOf(IllegalStateException.class);
	}
}
