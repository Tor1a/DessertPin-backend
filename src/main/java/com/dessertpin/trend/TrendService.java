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
		LocalDate start = end.minusDays(TrendRule.WINDOW_DAYS - 1);

		List<DailyRatio> series = source.fetch(keywords, start, end); // 트랜잭션 밖
		TrendEvaluation evaluation = TrendRule.evaluate(series, end);

		return tx.execute(status -> save(menuId, keywords, evaluation));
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
		if (e.rising() && !recentlyRecorded(menuId, key, observedAt)) {
			signalService.add(menuId, new CreateSignalRequest(SignalType.EXTERNAL_DEMAND, key, EVIDENCE_URL,
					note(e), observedAt));
			recorded = true;
		}
		return TrendResponse.from(snapshot, recorded);
	}

	/** 마지막 자동 신호의 관측 시작일과 새 신호의 관측 시작일이 28일 미만이면 중복으로 본다. */
	private boolean recentlyRecorded(Integer menuId, String sourceKey, Instant newObservedAt) {
		Boolean exists = jdbc.queryForObject(
				"select exists (select 1 from menu_signals where menu_id = ? and source_key = ? and observed_at > ?)",
				Boolean.class, menuId, sourceKey, java.sql.Timestamp.from(newObservedAt.minus(DEDUP_WINDOW)));
		return Boolean.TRUE.equals(exists);
	}

	static String note(TrendEvaluation e) {
		String tail = e.riseRatio() == null ? "직전 4주 검색 없음" : String.format(Locale.ROOT, "%.1f배", e.riseRatio());
		return String.format(Locale.ROOT, "네이버 검색어 트렌드 %s~%s: 최근 1주 평균 %.1f, 직전 4주 평균 %.1f (%s)",
				e.recentStart(), e.end(), e.recentAvg(), e.baselineAvg(), tail);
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
