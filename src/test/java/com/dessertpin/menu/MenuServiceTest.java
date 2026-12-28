package com.dessertpin.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.Signals;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class MenuServiceTest extends IntegrationTest {

	@Autowired
	MenuService service;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@BeforeEach
	void 메뉴를_비운다() {
		DbCleaner.clean(jdbc);
		clock.reset();
	}

	@AfterEach
	void 시계를_되돌린다() {
		clock.reset();
	}

	@Test
	void 최초_공개_시각은_처음_유행으로_올린_시각이고_다시_유행해도_그대로다() {
		Instant promotedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.set(promotedAt);
		Menu m = service.create("두쫀쿠", "dujjonku");
		assertThat(m.getFirstPublishedAt()).isNull();
		Signals.qualify(jdbc, m.getId());
		assertThat(service.changeStatus(m.getId(), MenuStatus.TRENDING, null).getFirstPublishedAt()).isEqualTo(promotedAt);

		clock.advance(Duration.ofDays(10));
		service.changeStatus(m.getId(), MenuStatus.FADING, null);
		clock.advance(Duration.ofDays(10));
		service.changeStatus(m.getId(), MenuStatus.TRENDING, null);

		Menu again = service.findAll().get(0);
		assertThat(again.getTrendingAt()).isEqualTo(promotedAt.plus(Duration.ofDays(20)));
		assertThat(again.getFirstPublishedAt()).isEqualTo(promotedAt);
	}

	@Test
	void 등록하면_CANDIDATE이고_공개_목록에_없다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		assertThat(m.getStatus()).isEqualTo(MenuStatus.CANDIDATE);
		assertThat(m.getDetectedAt()).isNotNull();
		assertThat(m.getStatusChangedAt()).isNotNull();
		assertThat(m.isSeasonal()).isFalse();
		assertThat(service.findPublicListed()).isEmpty();
		assertThat(service.findPublicBySlug("dujjonku")).isEmpty();
	}

	@Test
	void TRENDING으로_올리면_공개되고_trendingAt이_찍힌다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, m.getId());
		service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
		assertThat(service.findPublicListed()).extracting(Menu::getSlug).containsExactly("dujjonku");
		assertThat(service.findPublicBySlug("dujjonku").orElseThrow().getTrendingAt()).isNotNull();
	}

	@Test
	void ARCHIVED는_목록에_없지만_페이지는_남는다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		Signals.qualify(jdbc, m.getId());
		service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
		service.changeStatus(m.getId(), MenuStatus.FADING, null);
		service.changeStatus(m.getId(), MenuStatus.ARCHIVED, null);
		assertThat(service.findPublicListed()).isEmpty();
		assertThat(service.findPublicBySlug("dujjonku")).isPresent();
	}

	@Test
	void 허용되지_않는_전이는_거부하고_상태가_그대로다() {
		Menu m = service.create("두쫀쿠", "dujjonku");
		assertThatThrownBy(() -> service.changeStatus(m.getId(), MenuStatus.ARCHIVED, null))
			.isInstanceOf(InvalidStatusTransitionException.class);
		assertThatThrownBy(() -> service.changeStatus(m.getId(), MenuStatus.CANDIDATE, null))
			.isInstanceOf(InvalidStatusTransitionException.class);
		assertThat(service.findAll().get(0).getStatus()).isEqualTo(MenuStatus.CANDIDATE);
	}

	@Test
	void 같은_이름이나_slug는_DuplicateMenuException() {
		service.create("두쫀쿠", "dujjonku");
		assertThatThrownBy(() -> service.create("두쫀쿠", "other"))
			.isInstanceOf(DuplicateMenuException.class);
		assertThatThrownBy(() -> service.create("다른이름", "dujjonku"))
			.isInstanceOf(DuplicateMenuException.class);
		assertThat(service.findAll()).hasSize(1);
	}

	@Test
	void 없는_id는_MenuNotFoundException() {
		assertThatThrownBy(() -> service.changeStatus(999_999, MenuStatus.TRENDING, null))
			.isInstanceOf(MenuNotFoundException.class);
	}

	@Test
	void findPublicListed_status는_해당_상태만_돌려주고_공개_상태가_아니면_거부한다() {
		Menu t = service.create("유행", "t");
		Menu s = service.create("꾸준", "s");
		Menu f = service.create("시듦", "f");
		service.create("후보", "c");
		for (Menu m : new Menu[] {t, s, f}) {
			Signals.qualify(jdbc, m.getId());
			service.changeStatus(m.getId(), MenuStatus.TRENDING, null);
		}
		service.changeStatus(s.getId(), MenuStatus.STEADY, null);
		service.changeStatus(f.getId(), MenuStatus.FADING, null);
		assertThat(service.findPublicListed()).hasSize(3);
		assertThat(service.findPublicListed(MenuStatus.TRENDING)).extracting(Menu::getSlug).containsExactly("t");
		assertThat(service.findPublicListed(MenuStatus.FADING)).extracting(Menu::getSlug).containsExactly("f");
		assertThatThrownBy(() -> service.findPublicListed(MenuStatus.CANDIDATE))
			.isInstanceOf(InvalidStatusFilterException.class);
		assertThatThrownBy(() -> service.findPublicListed(MenuStatus.ARCHIVED))
			.isInstanceOf(InvalidStatusFilterException.class);
	}

	@Test
	void findAll은_id_내림차순이고_findPublicListed는_trendingAt_내림차순이다() throws Exception {
		Menu a = service.create("가", "a");
		Menu b = service.create("나", "b");
		// b를 먼저, a를 나중에 올린다. id 내림차순(b, a)과 달라야 trendingAt 정렬이 검증된다.
		Signals.qualify(jdbc, a.getId());
		Signals.qualify(jdbc, b.getId());
		service.changeStatus(b.getId(), MenuStatus.TRENDING, null);
		Thread.sleep(5);
		service.changeStatus(a.getId(), MenuStatus.TRENDING, null);
		assertThat(service.findAll()).extracting(Menu::getSlug).containsExactly("b", "a");
		assertThat(service.findPublicListed()).extracting(Menu::getSlug).containsExactly("a", "b");
	}
}
