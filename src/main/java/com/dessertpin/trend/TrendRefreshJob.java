package com.dessertpin.trend;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.trend.TrendSourceException.Reason;
import com.dessertpin.trend.dto.TrendResponse;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 후보·유행 중 메뉴의 검색 추이를 하루 한 번 갱신한다. 작업 자체는 트랜잭션이 아니므로
 * 한 메뉴의 실패가 다른 메뉴의 결과를 되돌리지 않는다.
 */
@Component
public class TrendRefreshJob {

	private static final Logger log = LoggerFactory.getLogger(TrendRefreshJob.class);
	private static final List<MenuStatus> TARGET_STATUSES = List.of(MenuStatus.CANDIDATE, MenuStatus.TRENDING);

	private final TrendService service;
	private final SearchTrendSource source;
	private final MenuRepository menus;
	private final TrendScheduleProperties properties;

	public TrendRefreshJob(TrendService service, SearchTrendSource source, MenuRepository menus,
			TrendScheduleProperties properties) {
		this.service = service;
		this.source = source;
		this.menus = menus;
		this.properties = properties;
	}

	@Scheduled(cron = "0 10 6 * * *", zone = "Asia/Seoul")
	public void scheduled() {
		if (!properties.scheduleEnabled()) {
			return;
		}
		try {
			TrendRunSummary s = runOnce();
			log.info("검색 추이 예약 작업 완료: 대상 {}, 조회 {}, 신호 {}, 실패 {}, 건너뜀 {}, 한도 초과로 중단 {}, 키 오류로 중단 {}",
					s.targets(), s.refreshed(), s.signalsRecorded(), s.failed(), s.skipped(), s.stoppedByRateLimit(),
					s.stoppedByAuthFailure());
		}
		catch (RuntimeException e) {
			log.warn("검색 추이 예약 작업 실패: {}", e.getClass().getSimpleName());
		}
	}

	public TrendRunSummary runOnce() {
		if (!source.available()) {
			return new TrendRunSummary(0, 0, 0, 0, true, false, false);
		}
		List<Integer> ids = menus.findAllByStatusInOrderByIdAsc(TARGET_STATUSES).stream().map(Menu::getId).toList();
		int refreshed = 0;
		int signals = 0;
		int failed = 0;
		boolean stopped = false;
		boolean authStopped = false;
		for (int i = 0; i < ids.size(); i++) {
			if (Thread.currentThread().isInterrupted()) {
				break;
			}
			if (i > 0 && !pause()) {
				break;
			}
			Integer id = ids.get(i);
			try {
				TrendResponse response = service.refresh(id);
				refreshed++;
				if (response.signalRecorded()) {
					signals++;
				}
			}
			catch (TrendSourceException e) {
				failed++;
				log.warn("검색 추이 조회 실패: menuId={}, reason={}", id, e.reason());
				if (e.reason() == Reason.RATE_LIMITED || e.reason() == Reason.DAILY_QUOTA) {
					stopped = true;
					break;
				}
				if (e.reason() == Reason.AUTH_FAILED) {
					authStopped = true;
					log.warn("검색 추이 실행 중단: reason={} (API 키를 확인하세요)", e.reason());
					break;
				}
			}
			catch (RuntimeException e) { // 조회 중 삭제된 메뉴 등. 키·응답 본문이 섞일 수 있어 메시지는 남기지 않는다.
				failed++;
				log.warn("검색 추이 갱신 실패: menuId={}, type={}", id, e.getClass().getSimpleName());
			}
		}
		return new TrendRunSummary(ids.size(), refreshed, signals, failed, false, stopped, authStopped);
	}

	/** 메뉴 사이에 잠시 쉰다. 인터럽트되면 false. */
	private boolean pause() {
		long ms = properties.pauseMillis();
		if (ms <= 0) {
			return true;
		}
		try {
			Thread.sleep(ms);
			return true;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}
}
