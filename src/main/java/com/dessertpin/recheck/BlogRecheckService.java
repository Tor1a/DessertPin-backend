package com.dessertpin.recheck;

import com.dessertpin.discovery.BlogPost;
import com.dessertpin.discovery.BlogTitleSource;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.recheck.BlogRecheckRunRepository.Counts;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import com.dessertpin.survey.HiddenReason;
import com.dessertpin.survey.StoreMenu;
import com.dessertpin.survey.StoreMenuRepository;
import com.dessertpin.trend.TrendSourceException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 판매 기록마다 "{가게 이름} {메뉴 이름}"을 블로그에서 검색해 확인일을 갱신하거나, 근거가 오래 없으면 숨긴다.
 * 기록 하나씩 따로 저장하고, 검색 호출은 트랜잭션 밖에서 한다. 실행은 예외를 던지지 않고 결과를 실행 기록에 남긴다.
 * 운영자 숨김(ADMIN)·판매 종료·매장 공개 여부·메뉴 상태·매장 last_checked_at은 건드리지 않는다.
 */
@Service
public class BlogRecheckService {

	private static final Logger log = LoggerFactory.getLogger(BlogRecheckService.class);
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final int RECENT_SKIP_DAYS = 7;
	private static final int MAX_CONSECUTIVE_ERRORS = 10;
	private static final int PROGRESS_SAVE_INTERVAL = 50;
	private static final String KEY_MISSING = "NAVER_KEY_MISSING";
	private static final String TOO_MANY_ERRORS = "TOO_MANY_ERRORS";

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final BlogTitleSource source;
	private final StoreMenuRepository storeMenus;
	private final MenuRepository menus;
	private final BlogRecheckRunRepository runs;
	private final PublicPaths publicPaths;
	private final ApplicationEventPublisher events;
	private final BlogRecheckProperties properties;
	private final Clock clock;

	// 테스트에서만 바꾼다. null이면 설정값을 쓴다.
	private volatile Integer dailyLimitOverride;

	public BlogRecheckService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
			BlogTitleSource source, StoreMenuRepository storeMenus, MenuRepository menus,
			BlogRecheckRunRepository runs, PublicPaths publicPaths, ApplicationEventPublisher events,
			BlogRecheckProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.tx = new TransactionTemplate(transactionManager);
		this.source = source;
		this.storeMenus = storeMenus;
		this.menus = menus;
		this.runs = runs;
		this.publicPaths = publicPaths;
		this.events = events;
		this.properties = properties;
		this.clock = clock;
	}

	private record Target(UUID id, UUID storeId, String storeName, String address, int menuId, String menuName) {
	}

	/** 실행 중 건수와 공개 페이지 갱신 대상. */
	private static final class Tally {
		int attempted;
		int verified;
		int hidden;
		int revived;
		int searches;
		final Set<Integer> changedMenuIds = new LinkedHashSet<>();
		final Set<String> changedAreaSlugs = new LinkedHashSet<>();

		Counts counts() {
			return new Counts(attempted, verified, hidden, revived, searches);
		}
	}

	/** 기록을 멈춘 까닭. 둘 다 null이면 끝까지 돌았다. */
	private record Stop(boolean quotaHit, String error) {
		static final Stop NONE = new Stop(false, null);
	}

	public int dailyLimit() {
		Integer override = dailyLimitOverride;
		return override != null ? override : properties.dailyLimit();
	}

	/** 오늘(KST) 남은 검색 호출 수. */
	public int remainingToday() {
		Instant startOfToday = LocalDate.now(clock.withZone(SEOUL)).atStartOfDay(SEOUL).toInstant();
		return Math.max(0, dailyLimit() - runs.searchesSince(startOfToday));
	}

	/** 한 번 실행한다. 던지지 않는다(실행 기록을 여는 DB 쓰기 자체가 실패하는 경우는 제외). */
	public BlogRecheckRun runOnce() {
		long runId = runs.start(clock.instant());
		Tally tally = new Tally();
		Stop stop = Stop.NONE;
		try {
			int remaining = remainingToday();
			if (remaining > 0) {
				stop = source.available() ? process(runId, remaining, tally) : new Stop(false, KEY_MISSING);
			}
		} catch (Exception e) {
			log.error("블로그 자동 재확인 중 예외: cause={}", e.getClass().getSimpleName());
			stop = new Stop(false, e.getClass().getSimpleName());
		}
		try {
			revalidate(tally);
		} catch (Exception e) {
			log.error("블로그 자동 재확인 페이지 갱신 준비 실패: cause={}", e.getClass().getSimpleName());
		}
		runs.finish(runId, tally.counts(), clock.instant(), stop.quotaHit(), stop.error());
		log.info("블로그 자동 재확인: attempted={}, verified={}, hidden={}, revived={}, searches={}, quotaHit={}, error={}",
				tally.attempted, tally.verified, tally.hidden, tally.revived, tally.searches, stop.quotaHit(),
				stop.error());
		return runs.find(runId).orElseThrow();
	}

	private Stop process(long runId, int limit, Tally tally) {
		int consecutiveErrors = 0;
		int savedSearches = 0;
		boolean first = true;
		for (Target target : targets(limit)) {
			// 실행 중에 죽어도 오늘 쓴 검색 수가 상한 계산에 남도록 중간중간 저장한다.
			if (tally.searches - savedSearches >= PROGRESS_SAVE_INTERVAL) {
				runs.saveProgress(runId, tally.counts());
				savedSearches = tally.searches;
			}
			if (!EvidenceMatcher.judgeable(target.storeName())) {
				// 이름이 짧으면 오탐 위험이 커서 검색하지 않는다. 다음 순번으로 미루기만 한다.
				jdbc.update("update store_menus set auto_checked_at = ? where id = ?",
						Timestamp.from(clock.instant()), target.id());
				continue;
			}
			if (!first) {
				pause();
			}
			first = false;

			List<String> areaNames = new ArrayList<>();
			List<String> areaSlugs = new ArrayList<>();
			jdbc.query("""
				select a.name, a.slug from store_areas sa join areas a on a.id = sa.area_id
				where sa.store_id = ? order by a.id
				""", rs -> {
				areaNames.add(rs.getString("name"));
				areaSlugs.add(rs.getString("slug"));
			}, target.storeId());
			MatchTarget match = new MatchTarget(target.storeName(), menuTerms(target),
					TownWords.of(target.address(), areaNames));

			List<BlogPost> posts;
			tally.searches++;
			tally.attempted++;
			try {
				posts = source.fetch(target.storeName() + " " + target.menuName(), 1);
			} catch (TrendSourceException e) {
				switch (e.reason()) {
					case DAILY_QUOTA:
						return new Stop(true, null);
					case UNAVAILABLE, AUTH_FAILED:
						return new Stop(false, e.reason().name());
					default:
						consecutiveErrors++;
						if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
							return new Stop(false, TOO_MANY_ERRORS);
						}
						continue;
				}
			}
			consecutiveErrors = 0;

			Instant now = clock.instant();
			LocalDate today = LocalDate.ofInstant(now, SEOUL);
			Optional<BlogPost> best = EvidenceMatcher.bestMatch(posts, match, today);
			boolean changed = Boolean.TRUE.equals(tx.execute(status -> apply(target.id(), best, now, tally)));
			if (changed) {
				tally.changedMenuIds.add(target.menuId());
				tally.changedAreaSlugs.addAll(areaSlugs);
			}
		}
		return Stop.NONE;
	}

	/** 결과를 저장한다. 공개 여부가 바뀌었으면(숨김·다시 보임) true. */
	private boolean apply(UUID id, Optional<BlogPost> best, Instant now, Tally tally) {
		StoreMenu storeMenu = storeMenus.findById(id).orElse(null);
		// 검색하는 사이 운영자가 내렸거나 판매를 끝냈으면 손대지 않는다.
		if (storeMenu == null || !storeMenu.isActive() || storeMenu.getHiddenReason() == HiddenReason.ADMIN) {
			return false;
		}
		if (best.isPresent()) {
			BlogPost post = best.get();
			boolean revived = storeMenu.autoVerify(post.link(), post.postDate().atStartOfDay(SEOUL).toInstant(), now);
			tally.verified++;
			if (revived) {
				tally.revived++;
			}
			return revived;
		}
		boolean hidden = storeMenu.autoMiss(now);
		if (hidden) {
			tally.hidden++;
		}
		return hidden;
	}

	private List<Target> targets(int limit) {
		Instant recent = clock.instant().minus(Duration.ofDays(RECENT_SKIP_DAYS));
		return jdbc.query("""
			select sm.id, s.id as store_id, s.name as store_name, s.address, m.id as menu_id, m.name as menu_name
			from store_menus sm
			join stores s on s.id = sm.store_id
			join menus m on m.id = sm.menu_id
			where sm.is_active
			  and (sm.hidden_reason is null or sm.hidden_reason = 'STALE')
			  and s.store_type in ('INDEPENDENT','CHAIN') and s.status = 'ACTIVE'
			  and m.status not in ('ARCHIVED','CANDIDATE')
			  and (sm.last_verified_at is null or sm.last_verified_at < ?)
			  and (sm.auto_checked_at is null or sm.auto_checked_at < ?)
			order by sm.auto_checked_at nulls first, sm.last_verified_at nulls first, sm.id
			limit ?
			""", (rs, i) -> new Target(rs.getObject("id", UUID.class), rs.getObject("store_id", UUID.class),
				rs.getString("store_name"), rs.getString("address"), rs.getInt("menu_id"),
				rs.getString("menu_name")), Timestamp.from(recent), Timestamp.from(recent), limit);
	}

	/** 메뉴 대표 이름과 별칭. */
	private List<String> menuTerms(Target target) {
		List<String> terms = new ArrayList<>(List.of(target.menuName()));
		terms.addAll(jdbc.queryForList(
				"select term_normalized from menu_terms where menu_id = ? and relation = 'ALIAS' order by id",
				String.class, target.menuId()));
		return terms;
	}

	private void pause() {
		long delay = properties.delayMs();
		if (delay <= 0) {
			return;
		}
		try {
			Thread.sleep(delay);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("블로그 자동 재확인이 중단되었습니다", e);
		}
	}

	/** 숨김·다시 보임이 있었으면 그 메뉴들과 매장 상권 페이지, 홈을 한 번에 갱신한다. 커밋 뒤에 리스너가 호출한다. */
	private void revalidate(Tally tally) {
		if (tally.changedMenuIds.isEmpty()) {
			return;
		}
		tx.executeWithoutResult(status -> {
			List<Menu> changed = menus.findAllById(tally.changedMenuIds);
			events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(changed, tally.changedAreaSlugs)));
		});
	}

	/** 테스트에서 하루 상한을 바꾼다. null이면 설정값으로 돌아간다. */
	void overrideDailyLimit(Integer limit) {
		this.dailyLimitOverride = limit;
	}
}
