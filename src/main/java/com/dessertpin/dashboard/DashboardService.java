package com.dessertpin.dashboard;

import com.dessertpin.discovery.DiscoveryQueryService;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.recheck.BlogRecheckRunRepository;
import com.dessertpin.recheck.BlogRecheckRunner;
import com.dessertpin.recheck.BlogRecheckService;
import com.dessertpin.recheck.dto.BlogRecheckRunResponse;
import com.dessertpin.report.ReportQueryService;
import com.dessertpin.search.SearchService;
import com.dessertpin.search.dto.UnmatchedSearch;
import com.dessertpin.signal.SignalProgress;
import com.dessertpin.survey.StoreRecheckRepository;
import com.dessertpin.survey.SurveyDue;
import com.dessertpin.survey.SurveyQueryService;
import com.dessertpin.survey.dto.SurveyCounts;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 각 수치는 해당 작업 화면이 쓰는 서비스 결과를 그대로 센다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

	private static final int TOP_STORES = 5;
	private static final int TOP_RECHECKS = 5;
	private static final int TOP_NO_STORE_VIEWS = 5;
	private static final int TOP_NEAR_PROMOTION = 5;
	private static final int TOP_RISING_UNSURVEYED = 5;
	private static final Duration TREND_FRESHNESS = Duration.ofDays(7);
	private static final Duration NO_STORE_VIEW_WINDOW = Duration.ofDays(7);
	private static final Duration AREA_REQUEST_WINDOW = Duration.ofDays(30);

	private final SurveyQueryService surveys;
	private final MenuRepository menus;
	private final MenuService menuService;
	private final DiscoveryQueryService discoveries;
	private final SearchService searches;
	private final Clock clock;
	private final JdbcTemplate jdbc;
	private final StoreRecheckRepository rechecks;
	private final ReportQueryService reports;
	private final BlogRecheckRunRepository blogRecheckRuns;
	private final BlogRecheckRunner blogRecheckRunner;
	private final BlogRecheckService blogRecheckService;

	public DashboardResponse dashboard() {
		List<Menu> candidates = menus.findAllByStatusInOrderByIdAsc(List.of(MenuStatus.CANDIDATE));
		Map<Integer, SignalProgress> progress = menuService.candidateProgress(candidates);
		return new DashboardResponse(survey(), promotable(candidates, progress),
				new DashboardResponse.Discoveries(discoveries.pendingTerms().size()), unmatched(),
				noStoreViews(), nearPromotion(candidates, progress), risingUnsurveyed(), rechecks(),
				new DashboardResponse.Reports(reports.pendingGroupCount()), blogRecheck());
	}

	private DashboardResponse.Survey survey() {
		SurveyQueryService.TodoSummary summary = surveys.todoSummary(null);
		SurveyCounts counts = summary.counts();
		List<DashboardResponse.DueStore> top = summary.todoStores().stream()
				.limit(TOP_STORES)
				.map(s -> new DashboardResponse.DueStore(s.getId(), s.getName(), s.getLastCheckedAt(),
						SurveyDue.dueAt(s)))
				.toList();
		return new DashboardResponse.Survey(counts.todo(), counts.unchecked(), counts.overdue(), top);
	}

	/** 마지막 실행 기록. 기록이 없으면 null. */
	private BlogRecheckRunResponse blogRecheck() {
		// 실행 중 여부를 먼저 읽는다(관리자 API와 같은 까닭).
		boolean running = blogRecheckRunner.isRunning();
		return blogRecheckRuns.latest()
				.map(run -> BlogRecheckRunResponse.of(run, blogRecheckService.dailyLimit(), running))
				.orElse(null);
	}

	private DashboardResponse.Rechecks rechecks() {
		List<StoreRecheckRepository.Recheck> open = rechecks.findOpen();
		List<DashboardResponse.Recheck> top = open.stream()
				.limit(TOP_RECHECKS)
				.map(r -> new DashboardResponse.Recheck(r.storeId(), r.storeName(), r.menuName(), r.kind(),
						r.requestedAt()))
				.toList();
		return new DashboardResponse.Rechecks(open.size(), top);
	}

	private List<DashboardResponse.PromotableMenu> promotable(List<Menu> candidates,
			Map<Integer, SignalProgress> progress) {
		return candidates.stream()
				.filter(m -> progress.get(m.getId()).promotable())
				.sorted(Comparator.comparing(Menu::getName))
				.map(m -> new DashboardResponse.PromotableMenu(m.getId(), m.getName()))
				.toList();
	}

	private List<DashboardResponse.NearPromotion> nearPromotion(List<Menu> candidates,
			Map<Integer, SignalProgress> progress) {
		return candidates.stream()
				.filter(m -> progress.get(m.getId()).nearPromotion())
				.map(m -> new DashboardResponse.NearPromotion(m.getId(), m.getName(), progress.get(m.getId()),
						progress.get(m.getId()).earliestExpiry()))
				.sorted(Comparator.comparing(DashboardResponse.NearPromotion::earliestExpiry))
				.limit(TOP_NEAR_PROMOTION)
				.toList();
	}

	/** 메뉴의 가장 최근 스냅숏이 급상승인데, 판단 불가가 아닌 조사 기록을 가진 영업 중 개인 매장·체인 지점이 없는 메뉴. */
	private List<DashboardResponse.RisingUnsurveyed> risingUnsurveyed() {
		return jdbc.query("""
				with latest as (
				  select distinct on (menu_id) menu_id, is_rising, rise_ratio, fetched_at
				  from menu_trend_snapshots
				  order by menu_id, fetched_at desc, source
				)
				select m.id, m.name, t.rise_ratio, t.fetched_at
				from latest t
				join menus m on m.id = t.menu_id
				where t.is_rising and t.fetched_at >= ? and m.status <> 'ARCHIVED'
				  and not exists (
				    select 1 from menu_checks c
				    join stores s on s.id = c.store_id
				    where c.menu_id = m.id and c.result <> 'INCONCLUSIVE'
				      and s.store_type in ('INDEPENDENT', 'CHAIN') and s.status = 'ACTIVE')
				order by t.rise_ratio desc nulls last, m.name
				limit ?
				""",
				(rs, i) -> new DashboardResponse.RisingUnsurveyed(rs.getInt("id"), rs.getString("name"),
						rs.getObject("rise_ratio", Double.class), rs.getTimestamp("fetched_at").toInstant()),
				clock.instant().minus(TREND_FRESHNESS).atOffset(ZoneOffset.UTC), TOP_RISING_UNSURVEYED);
	}

	private DashboardResponse.Searches unmatched() {
		List<UnmatchedSearch> unmatched = searches.unmatched();
		int withCandidates = (int) unmatched.stream().filter(s -> !s.candidates().isEmpty()).count();
		return new DashboardResponse.Searches(unmatched.size(), withCandidates);
	}

	/** 판매처 없는 조회와 조사 요청을 상권×메뉴로 합친다. 후보로 되돌아간 메뉴는 공개 화면이 없으므로 뺀다. */
	private DashboardResponse.NoStoreViews noStoreViews() {
		// 메뉴가 없는 행(관심 저장·해제)은 조회 기록이 아니다.
		Timestamp first = jdbc.queryForObject("select min(created_at) from usage_events where menu_id is not null",
				Timestamp.class);
		Instant now = clock.instant();
		// 요청은 보관한 메뉴이거나 지금 공개 판매처가 생긴 곳이면 세지 않는다.
		List<DashboardResponse.NoStoreView> top = jdbc.query("""
				with views as (
				  select area_id, menu_id, count(*) as views, count(distinct visitor_id) as visitors
				  from usage_events
				  where event_type = 'AREA_MENU_VIEW' and public_store_count = 0 and created_at > ?
				  group by area_id, menu_id
				), requests as (
				  select r.area_id, r.menu_id, count(distinct r.visitor_id) as requesters
				  from area_requests r
				  join menus rm on rm.id = r.menu_id
				  where r.created_at > ? and rm.status <> 'ARCHIVED'
				    and not exists (
				      select 1 from public_store_menus v
				      join store_areas sa on sa.store_id = v.store_id
				      where v.menu_id = r.menu_id and sa.area_id = r.area_id)
				  group by r.area_id, r.menu_id
				)
				select a.slug as area_slug, a.name as area_name, m.slug as menu_slug, m.name as menu_name,
				       coalesce(e.views, 0) as views, coalesce(e.visitors, 0) as visitors,
				       coalesce(r.requesters, 0) as requesters
				from views e
				full join requests r using (area_id, menu_id)
				join areas a on a.id = area_id
				join menus m on m.id = menu_id
				where m.status <> 'CANDIDATE'
				order by requesters desc, visitors desc, a.name, m.name
				limit ?
				""",
				(rs, i) -> new DashboardResponse.NoStoreView(rs.getString("area_slug"), rs.getString("area_name"),
						rs.getString("menu_slug"), rs.getString("menu_name"), rs.getInt("views"),
						rs.getInt("visitors"), rs.getInt("requesters")),
				now.minus(NO_STORE_VIEW_WINDOW).atOffset(ZoneOffset.UTC),
				now.minus(AREA_REQUEST_WINDOW).atOffset(ZoneOffset.UTC), TOP_NO_STORE_VIEWS);
		return new DashboardResponse.NoStoreViews(first == null ? null : first.toInstant(), top);
	}
}
