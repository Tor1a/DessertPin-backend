package com.dessertpin.menu;

import com.dessertpin.signal.MenuSignalRepository;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.signal.SignalStanding;
import com.dessertpin.signal.SignalType;
import com.dessertpin.trend.MenuTrendSnapshot;
import com.dessertpin.trend.MenuTrendSnapshotRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개 메뉴 페이지에 싣는 유행 근거. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuEvidenceService {

	private static final String SEARCH_SOURCE_KEY = "naver-datalab";
	private static final String SEARCH_SOURCE_NAME = "네이버 검색";
	private static final String STORE_KEY_PREFIX = "store:";
	private static final int SEARCH_FRESH_DAYS = 14;
	private static final int SEARCH_RECENT_DAYS = 7;
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	public record Search(double recentAvg, double baselineAvg, Double riseRatio, LocalDate recentFrom,
			LocalDate recentTo, String source, List<Week> weekly) {
	}

	/** 7일 구간(from~to)의 검색 관심도 평균. */
	public record Week(LocalDate from, LocalDate to, double avg) {
	}

	public record MenuEvidence(Search search, int newLaunchStoreCount, long newLaunchWindowDays) {
	}

	private final MenuTrendSnapshotRepository snapshots;
	private final MenuSignalRepository signals;
	private final NamedParameterJdbcTemplate jdbc;
	private final Clock clock;

	/** 보관한 메뉴는 유행 근거를 보여주지 않으므로 null. */
	public MenuEvidence evidence(Menu menu) {
		if (menu.getStatus() == MenuStatus.ARCHIVED) {
			return null;
		}
		return new MenuEvidence(search(menu.getId()), newLaunchStoreCount(menu.getId()),
				SignalType.SUPPLY.validity().toDays());
	}

	private Search search(Integer menuId) {
		LocalDate oldest = LocalDate.now(clock.withZone(SEOUL)).minusDays(SEARCH_FRESH_DAYS);
		return snapshots.find(menuId, SEARCH_SOURCE_KEY)
				.filter(s -> s.getEndDate() != null && !s.getEndDate().isBefore(oldest))
				.map(MenuEvidenceService::toSearch)
				.orElse(null);
	}

	private static Search toSearch(MenuTrendSnapshot s) {
		return new Search(s.getRecentAvg(), s.getBaselineAvg(), s.getRiseRatio(),
				s.getEndDate().minusDays(SEARCH_RECENT_DAYS - 1), s.getEndDate(), SEARCH_SOURCE_NAME,
				weekly(s.getWeeklyAverages(), s.getEndDate()));
	}

	/** 주간 평균은 오래된 주부터이고 마지막 주가 endDate에 끝난다. */
	private static List<Week> weekly(List<Double> averages, LocalDate endDate) {
		return IntStream.range(0, averages.size())
				.mapToObj(i -> {
					LocalDate to = endDate.minusDays(7L * (averages.size() - 1 - i));
					return new Week(to.minusDays(6), to, averages.get(i));
				})
				.toList();
	}

	/** 인정된 공급 신호 가운데 조사에서 온 것(store: 키)의 개인 매장·체인 지점 수. */
	private int newLaunchStoreCount(Integer menuId) {
		Set<UUID> storeIds = PromotionRule.evaluate(signals.findAllByMenuId(menuId), Instant.now(clock)).judged()
				.stream()
				.filter(j -> j.standing() == SignalStanding.COUNTED
						&& j.signal().getSignalType() == SignalType.SUPPLY)
				.flatMap(j -> storeId(j.signal().getSourceKey()))
				.collect(Collectors.toSet());
		if (storeIds.isEmpty()) {
			return 0;
		}
		return jdbc.queryForObject(
				"select count(*) from stores where store_type in ('INDEPENDENT', 'CHAIN') and id in (:ids)",
				new MapSqlParameterSource("ids", storeIds), Integer.class);
	}

	/** store:{uuid} 형식이 아니면 비어 있다. 손으로 넣은 출처에는 어떤 문자열이든 올 수 있다. */
	private static Stream<UUID> storeId(String sourceKey) {
		if (!sourceKey.startsWith(STORE_KEY_PREFIX)) {
			return Stream.empty();
		}
		try {
			return Stream.of(UUID.fromString(sourceKey.substring(STORE_KEY_PREFIX.length())));
		} catch (IllegalArgumentException e) {
			return Stream.empty();
		}
	}
}
