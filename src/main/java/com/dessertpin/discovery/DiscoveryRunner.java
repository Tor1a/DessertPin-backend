package com.dessertpin.discovery;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 예약 작업과 관리자 요청이 함께 쓰는 단일 스레드 실행기. 한 번에 하나만 돈다. */
@Component
public class DiscoveryRunner {

	private static final Logger log = LoggerFactory.getLogger(DiscoveryRunner.class);

	private final DiscoveryService service;
	private final DiscoveryProperties properties;
	private final AtomicBoolean running = new AtomicBoolean();
	private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "discovery-runner");
		thread.setDaemon(true);
		return thread;
	});

	public DiscoveryRunner(DiscoveryService service, DiscoveryProperties properties) {
		this.service = service;
		this.properties = properties;
	}

	@Scheduled(cron = "0 40 5 * * *", zone = "Asia/Seoul")
	public void scheduled() {
		if (!properties.scheduleEnabled()) {
			return;
		}
		if (!start()) {
			log.info("후보 발견 예약 작업 건너뜀: 이미 실행 중");
		}
	}

	/** 실행 중이 아니면 실행기에 넣고 true. 이미 실행 중이면 false. */
	public boolean start() {
		if (!running.compareAndSet(false, true)) {
			return false;
		}
		try {
			executor.execute(() -> {
				try {
					service.runOnce();
				}
				catch (RuntimeException e) { // runOnce는 던지지 않지만 실행기 스레드가 죽지 않도록 한 번 더 막는다.
					log.warn("후보 발견 실행 실패: type={}", e.getClass().getSimpleName());
				}
				finally {
					running.set(false);
				}
			});
			return true;
		}
		catch (RejectedExecutionException e) {
			running.set(false);
			return false;
		}
	}

	public boolean isRunning() {
		return running.get();
	}

	@PreDestroy
	public void shutdown() {
		executor.shutdownNow();
	}
}
