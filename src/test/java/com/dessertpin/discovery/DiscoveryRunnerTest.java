package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.StubBlogTitleSource;
import com.dessertpin.support.StubTermClassifier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class DiscoveryRunnerTest extends IntegrationTest {

	@Autowired
	DiscoveryRunner runner;

	@Autowired
	DiscoveryService service;

	@Autowired
	DiscoveryProperties properties;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	StubBlogTitleSource source;

	@Autowired
	StubTermClassifier classifier;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		source.reset();
		classifier.reset();
	}

	@AfterEach
	void 끝날_때까지_기다린다() throws InterruptedException {
		source.reset();
		waitUntilIdle(runner);
	}

	private static void waitUntilIdle(DiscoveryRunner target) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (target.isRunning() && System.nanoTime() < deadline) {
			Thread.sleep(20);
		}
		assertThat(target.isRunning()).isFalse();
	}

	private int 실행_기록() {
		return jdbc.queryForObject("select count(*) from discovery_runs", Integer.class);
	}

	@Test
	void 시작하면_끝난_뒤_실행_기록이_한_건_남는다() throws InterruptedException {
		assertThat(runner.start()).isTrue();

		waitUntilIdle(runner);

		assertThat(실행_기록()).isEqualTo(1);
	}

	@Test
	void 실행_중에는_다시_시작할_수_없다() throws InterruptedException {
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
		source.willReturn("디저트", 1, java.util.List.of());

		assertThat(runner.start()).isTrue();
		assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
		assertThat(runner.isRunning()).isTrue();
		assertThat(runner.start()).isFalse();

		release.countDown();
		waitUntilIdle(runner);
		assertThat(실행_기록()).isEqualTo(1);
		assertThat(runner.start()).isTrue();
	}

	@Test
	void 예약이_꺼져_있으면_예약_실행은_아무것도_하지_않는다() {
		runner.scheduled();

		assertThat(runner.isRunning()).isFalse();
		assertThat(source.calls()).isZero();
		assertThat(실행_기록()).isZero();
	}

	@Test
	void 예약이_켜져_있으면_예약_실행이_시작한다() throws InterruptedException {
		DiscoveryProperties enabled = new DiscoveryProperties(true, properties.minPosts(),
			properties.maxClassifyPerRun(), properties.pagesPerQuery(), properties.queries(), properties.ollama());
		DiscoveryRunner scheduledRunner = new DiscoveryRunner(service, enabled);
		try {
			scheduledRunner.scheduled();
			waitUntilIdle(scheduledRunner);

			assertThat(실행_기록()).isEqualTo(1);
		}
		finally {
			scheduledRunner.shutdown();
		}
	}
}
