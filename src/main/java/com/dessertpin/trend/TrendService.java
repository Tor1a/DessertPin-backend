package com.dessertpin.trend;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuTerm;
import com.dessertpin.menu.MenuTermRepository;
import com.dessertpin.menu.TermNormalizer;
import com.dessertpin.menu.TermRelation;
import com.dessertpin.signal.MenuSignalService;
import com.dessertpin.signal.SignalType;
import com.dessertpin.signal.dto.CreateSignalRequest;
import com.dessertpin.trend.dto.TrendResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 조회 → 판정 → 최신 결과 저장 → 신호 기록. 외부 호출은 트랜잭션 밖에서 하고,
 * 저장과 신호 기록만 한 트랜잭션으로 묶는다(self-invocation을 피하려고 TransactionTemplate을 쓴다).
 */
@Service
public class TrendService {

	static final String EVIDENCE_URL = "https://datalab.naver.com/keyword/trendSearch.naver";
	static final int MAX_KEYWORDS = 5;
	static final Duration DEDUP_WINDOW = Duration.ofDays(28);
	static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final SearchTrendSource source;
	private final MenuRepository menus;
	private final MenuTermRepository terms;
	private final MenuTrendSnapshotRepository snapshots;
	private final MenuSignalService signalService;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final Clock clock;

	public TrendService(SearchTrendSource source, MenuRepository menus, MenuTermRepository terms,
			MenuTrendSnapshotRepository snapshots, MenuSignalService signalService, JdbcTemplate jdbc,
			PlatformTransactionManager txManager, Clock clock) {
		this.source = source;
		this.menus = menus;
		this.terms = terms;
		this.snapshots = snapshots;
		this.signalService = signalService;
		this.jdbc = jdbc;
		this.tx = new TransactionTemplate(txManager);
		this.clock = clock;
	}

	/** 조회·판정·저장·신호 기록. 메뉴가 없으면 MenuNotFoundException. 출처 오류는 TrendSourceException 그대로. */
	public TrendResponse refresh(Integer menuId) {
		Menu menu = menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
		List<String> keywords = keywordsFor(menu.getName(), terms.findAllByMenuIdOrderByIdAsc(menuId));
		LocalDate end = LocalDate.now(clock.withZone(SEOUL)).minusDays(1);
		// 어제 값이 아직 게시되지 않은 경우에 대비해 하루 더 앞에서부터 57일을 조회한다.
		LocalDate start = end.minusDays(TrendRule.WINDOW_DAYS);

		List<DailyRatio> series = source.fetch(keywords, start, end); // 트랜잭션 밖
		TrendEvaluation evaluation = TrendRule.evaluate(series, evaluationEnd(series, end));

		return tx.execute(status -> save(menuId, keywords, evaluation));
	}

	/**
	 * 어제 값이 아직 없고 그제 값은 있으면(당일 게시 지연) 창을 하루 앞당긴다. 0으로 읽혀 평균이 깎이는 것을 막는다.
	 * 그보다 더 비어 있으면 앞당기지 않고 평소처럼 없는 날을 0으로 본다.
	 */
	private static LocalDate evaluationEnd(List<DailyRatio> series, LocalDate end) {
		if (series.isEmpty() || hasDay(series, end) || !hasDay(series, end.minusDays(1))) {
			return end;
		}
		return end.minusDays(1);
	}

	private static boolean hasDay(List<DailyRatio> series, LocalDate day) {
		return series.stream().anyMatch(r -> r.date().equals(day));
	}

	private TrendResponse save(Integer menuId, List<String> keywords, TrendEvaluation e) {
		// 같은 메뉴의 동시 조회가 스냅숏 기본 키·신호 중복 판단에서 겹치지 않도록 메뉴 행을 잠근다.
		List<Integer> locked = jdbc.queryForList("select id from menus where id = ? for update", Integer.class, menuId);
		if (locked.isEmpty()) {
			throw new MenuNotFoundException(menuId);
		}
		Instant now = Instant.now(clock);
		String key = source.key();
		MenuTrendSnapshot snapshot = snapshots.find(menuId, key).orElseGet(() -> MenuTrendSnapshot.of(menuId, key));
		snapshot.update(now, e, keywords);
		snapshots.saveAndFlush(snapshot);

		boolean recorded = false;
		Instant observedAt = e.recentStart().atStartOfDay(SEOUL).toInstant();
		if (e.rising() && !recentlyRecorded(snapshot, observedAt)) {
			// 같은 기간 신호가 이미 있어도 기록 시각은 남겨 28일 간격을 이어 간다.
			recorded = signalService.addIfAbsent(menuId, new CreateSignalRequest(SignalType.EXTERNAL_DEMAND, key,
					EVIDENCE_URL, note(e), observedAt)).isPresent();
			snapshot.markSignalRecorded(observedAt);
			snapshots.saveAndFlush(snapshot);
		}
		return TrendResponse.from(snapshot, recorded);
	}

	/**
	 * 마지막 자동 신호의 관측 시작일과 새 신호의 관측 시작일이 28일 미만이면 중복으로 본다.
	 * 신호 테이블이 아니라 스냅숏에 남긴 기록을 보므로 운영자가 신호를 지워도 다시 쌓이지 않는다.
	 */
	private static boolean recentlyRecorded(MenuTrendSnapshot snapshot, Instant newObservedAt) {
		Instant last = snapshot.getLastSignalObservedAt();
		return last != null && newObservedAt.isBefore(last.plus(DEDUP_WINDOW));
	}

	static String note(TrendEvaluation e) {
		String tail = e.riseRatio() == null ? "직전 4주 검색 없음" : truncate1(e.riseRatio()) + "배";
		return String.format(Locale.ROOT, "네이버 검색어 트렌드 %s~%s: 최근 1주 평균 %.1f, 직전 4주 평균 %.1f (%s)",
				e.recentStart(), e.end(), e.recentAvg(), e.baselineAvg(), tail);
	}

	/** 소수 첫째 자리까지 버림. 1.96을 2.0으로 올려 임계값과 어긋나 보이지 않게 한다. */
	static String truncate1(double value) {
		return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).toPlainString();
	}

	public Optional<TrendResponse> latest(Integer menuId) {
		return snapshots.find(menuId, source.key()).map(s -> TrendResponse.from(s, false));
	}

	/** 메뉴 이름, 이어서 ALIAS 표기(id 순). 정규화가 같은 것은 한 번만, 최대 5개. */
	public static List<String> keywordsFor(String menuName, List<MenuTerm> terms) {
		Set<String> seen = new LinkedHashSet<>();
		List<String> result = new ArrayList<>();
		seen.add(TermNormalizer.normalize(menuName));
		result.add(menuName);
		for (MenuTerm t : terms) {
			if (result.size() >= MAX_KEYWORDS) {
				break;
			}
			if (t.getRelation() == TermRelation.ALIAS && seen.add(TermNormalizer.normalize(t.getTermNormalized()))) {
				result.add(t.getTermNormalized());
			}
		}
		return result;
	}
}
