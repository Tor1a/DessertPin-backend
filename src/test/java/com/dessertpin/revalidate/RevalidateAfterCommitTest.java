package com.dessertpin.revalidate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.menu.InvalidStatusTransitionException;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.Signals;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class RevalidateAfterCommitTest extends IntegrationTest {

	@Autowired
	MenuService service;

	@Autowired
	RecordingPageRevalidator revalidator;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	PlatformTransactionManager txManager;

	@BeforeEach
	void 초기화한다() {
		DbCleaner.clean(jdbc);
		revalidator.reset();
	}

	@Test
	void 상태_변경이_커밋되면_홈과_메뉴_경로를_한_번_보낸다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, m.getId());
		service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
		assertThat(revalidator.calls()).containsExactly(List.of("/", "/menus/dujjonku"));
	}

	@Test
	void 등록만으로는_보내지_않는다() {
		service.create("두쫀쿠", "dujjonku");
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 전이가_거부되면_보내지_않는다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		assertThatThrownBy(() -> service.changeStatus(m.getId(), MenuStatus.ARCHIVED, null))
			.isInstanceOf(InvalidStatusTransitionException.class);
		assertThat(revalidator.calls()).isEmpty();
	}

	@Test
	void 바깥_트랜잭션이_롤백되면_보내지_않는다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, m.getId());
		new TransactionTemplate(txManager).executeWithoutResult(status -> {
			service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
			status.setRollbackOnly();
		});
		assertThat(revalidator.calls()).isEmpty();
		assertThat(jdbc.queryForObject("select status from menus where id = ?", String.class, m.getId()))
			.isEqualTo("CANDIDATE");
	}

	@Test
	void 재생성_호출이_실패해도_상태_변경은_저장돼_있다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, m.getId());
		revalidator.failOnCall(true);
		service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(jdbc.queryForObject("select status from menus where id = ?", String.class, m.getId()))
			.isEqualTo("TRENDING");
	}
}
