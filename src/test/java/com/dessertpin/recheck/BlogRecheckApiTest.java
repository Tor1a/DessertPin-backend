package com.dessertpin.recheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.PublicFixtures;
import com.dessertpin.support.StubBlogTitleSource;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class BlogRecheckApiTest extends IntegrationTest {

	private static final String RUN = "/api/admin/blog-recheck/run";
	private static final String LATEST = "/api/admin/blog-recheck/runs/latest";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	BlogRecheckRunner runner;

	@Autowired
	BlogRecheckService service;

	@Autowired
	StubBlogTitleSource source;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		waitUntilIdle();
		DbCleaner.clean(jdbc);
		source.reset();
		service.overrideDailyLimit(null);
		admin = AdminLogin.login(mvc);
	}

	@AfterEach
	void 끝날_때까지_기다린다() throws InterruptedException {
		source.reset();
		waitUntilIdle();
		service.overrideDailyLimit(null);
	}

	private void waitUntilIdle() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (runner.isRunning() && System.nanoTime() < deadline) {
			Thread.sleep(20);
		}
		assertThat(runner.isRunning()).isFalse();
	}

	/** 검색 대상이 되는 판매 기록 하나. */
	private void 판매_기록() {
		int menuId = PublicFixtures.menu(jdbc, "meringue-roll", "머랭롤", "TRENDING");
		UUID storeId = jdbc.queryForObject("""
			insert into stores(name, address, lat, lng, store_type, status, is_published, first_published_at)
			values ('르빵집 중동점', '경기 부천시 원미구 길주로 105', 37.5, 126.7, 'INDEPENDENT', 'ACTIVE', true, now())
			returning id
			""", UUID.class);
		jdbc.update("""
			insert into store_menus(store_id, menu_id, source_type, source_url, source_published_at,
			  first_seen_on, last_verified_at, published_at, first_published_at)
			values (?, ?, 'PUBLIC_POST', 'https://old.example/post', now() - interval '40 days', current_date - 60,
			  now() - interval '40 days', now() - interval '40 days', now() - interval '40 days')
			""", storeId, menuId);
	}

	private ResultActions run() throws Exception {
		return mvc.perform(admin.auth(post(RUN)));
	}

	private ResultActions latest() throws Exception {
		return mvc.perform(admin.auth(get(LATEST)));
	}

	@Test
	void 관리자가_아니면_401() throws Exception {
		Cookie csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");

		mvc.perform(post(RUN).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
				.andExpect(status().isUnauthorized());
		mvc.perform(get(LATEST)).andExpect(status().isUnauthorized());
	}

	@Test
	void 실행하면_202이고_결과를_읽을_수_있다() throws Exception {
		판매_기록();

		run().andExpect(status().isAccepted())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(content().string(""));
		waitUntilIdle();

		latest().andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.startedAt").isString())
				.andExpect(jsonPath("$.finishedAt").isString())
				.andExpect(jsonPath("$.attempted").value(1))
				.andExpect(jsonPath("$.verified").value(0))
				.andExpect(jsonPath("$.hidden").value(0))
				.andExpect(jsonPath("$.revived").value(0))
				.andExpect(jsonPath("$.searches").value(1))
				.andExpect(jsonPath("$.dailyLimit").value(500))
				.andExpect(jsonPath("$.quotaHit").value(false))
				.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.running").value(false));
	}

	@Test
	void 실행_중이면_409() throws Exception {
		판매_기록();
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		source.onFetch(() -> {
			entered.countDown();
			try {
				release.await(10, TimeUnit.SECONDS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		try {
			run().andExpect(status().isAccepted());
			assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

			run().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BLOG_RECHECK_RUNNING"));
			latest().andExpect(status().isOk())
					.andExpect(jsonPath("$.running").value(true))
					.andExpect(jsonPath("$.finishedAt").value(org.hamcrest.Matchers.nullValue()));
		}
		finally {
			release.countDown();
		}
	}

	@Test
	void 하루_상한이_0이면_400() throws Exception {
		service.overrideDailyLimit(0);

		run().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BLOG_RECHECK_DISABLED"));
		latest().andExpect(status().isNoContent());
	}

	@Test
	void 하루_상한이_음수여도_400() throws Exception {
		service.overrideDailyLimit(-1);

		run().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BLOG_RECHECK_DISABLED"));
	}

	@Test
	void 기록이_없으면_204() throws Exception {
		latest().andExpect(status().isNoContent())
				.andExpect(header().string("Cache-Control", "private, no-store"));
	}

	@Test
	void 실행_중_예외여도_기록이_닫힌다() throws Exception {
		판매_기록();
		source.onFetch(() -> {
			throw new IllegalStateException("터짐(테스트)");
		});

		run().andExpect(status().isAccepted());
		waitUntilIdle();

		latest().andExpect(status().isOk())
				.andExpect(jsonPath("$.finishedAt").isString())
				.andExpect(jsonPath("$.error").value("IllegalStateException"))
				.andExpect(jsonPath("$.running").value(false));
		source.reset();
		run().andExpect(status().isAccepted());
	}
}
