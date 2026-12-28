package com.dessertpin.dashboard;

import com.dessertpin.discovery.DiscoveryQueryService;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.search.SearchService;
import com.dessertpin.search.dto.UnmatchedSearch;
import com.dessertpin.signal.SignalProgress;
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
	private static final int TOP_NO_STORE_VIEWS = 5;
	private static final int TOP_NEAR_PROMOTION = 5;
	private static final Duration NO_STORE_VIEW_WINDOW = Duration.ofDays(7);

	private final SurveyQueryService surveys;
	private final MenuRepository menus;
	private final MenuService menuService;
	private final DiscoveryQueryService discoveries;
	private final SearchService searches;
	private final Clock clock;
	private final JdbcTemplate jdbc;

	public DashboardResponse dashboard() {
		List<Menu> candidates = menus.findAllByStatusInOrderByIdAsc(List.of(MenuStatus.CANDIDATE));
		Map<Integer, SignalProgress> progress = menuService.candidateProgress(candidates);
		return new DashboardResponse(survey(), promotable(candidates, progress),
				new DashboardResponse.Discoveries(discoveries.pendingTerms().size()), unmatched(),
				noStoreViews(), nearPromotion(candidates, progress));
	}

	private DashboardResponse.Survey survey() {
		SurveyQueryService.DueSummary summary = surveys.dueSummary(null);
		SurveyCounts counts = summary.counts();
		List<DashboardResponse.DueStore> top = summary.dueStores().stream()
				.limit(TOP_STORES)
				.map(s -> new DashboardResponse.DueStore(s.getId(), s.getName(), s.getLastCheckedAt(),
						SurveyDue.dueAt(s)))
				.toList();
		return new DashboardResponse.Survey(counts.unchecked(), counts.overdue(), top);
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

	private DashboardResponse.Searches unmatched() {
		List<UnmatchedSearch> unmatched = searches.unmatched();
		int withCandidates = (int) unmatched.stream().filter(s -> !s.candidates().isEmpty()).count();
		return new DashboardResponse.Searches(unmatched.size(), withCandidates);
	}

	/** 후보로 되돌아간 메뉴는 공개 화면이 없으므로 뺀다. */
	private DashboardResponse.NoStoreViews noStoreViews() {
		Timestamp first = jdbc.queryForObject("select min(created_at) from usage_events", Timestamp.class);
		List<DashboardResponse.NoStoreView> top = jdbc.query("""
				select a.slug as area_slug, a.name as area_name, m.slug as menu_slug, m.name as menu_name,
				       count(*) as views, count(distinct e.visitor_id) as visitors
				from usage_events e
				join areas a on a.id = e.area_id
				join menus m on m.id = e.menu_id
				where e.event_type = 'AREA_MENU_VIEW' and e.public_store_count = 0
				  and e.created_at > ? and m.status <> 'CANDIDATE'
				group by a.id, m.id
				order by visitors desc, views desc, a.name, m.name
				limit ?
				""",
				(rs, i) -> new DashboardResponse.NoStoreView(rs.getString("area_slug"), rs.getString("area_name"),
						rs.getString("menu_slug"), rs.getString("menu_name"), rs.getInt("views"),
						rs.getInt("visitors")),
				clock.instant().minus(NO_STORE_VIEW_WINDOW).atOffset(ZoneOffset.UTC), TOP_NO_STORE_VIEWS);
		return new DashboardResponse.NoStoreViews(first == null ? null : first.toInstant(), top);
	}
}
