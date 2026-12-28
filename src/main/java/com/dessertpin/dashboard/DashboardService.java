package com.dessertpin.dashboard;

import com.dessertpin.discovery.DiscoveryQueryService;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.search.SearchService;
import com.dessertpin.search.dto.UnmatchedSearch;
import com.dessertpin.signal.MenuSignalRepository;
import com.dessertpin.signal.PromotionRule;
import com.dessertpin.survey.SurveyDue;
import com.dessertpin.survey.SurveyQueryService;
import com.dessertpin.survey.dto.SurveyCounts;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 각 수치는 해당 작업 화면이 쓰는 서비스 결과를 그대로 센다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

	private static final int TOP_STORES = 5;

	private final SurveyQueryService surveys;
	private final MenuRepository menus;
	private final MenuSignalRepository signals;
	private final DiscoveryQueryService discoveries;
	private final SearchService searches;
	private final Clock clock;

	public DashboardResponse dashboard() {
		return new DashboardResponse(survey(), promotable(),
				new DashboardResponse.Discoveries(discoveries.pendingTerms().size()), unmatched());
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

	private List<DashboardResponse.PromotableMenu> promotable() {
		Instant now = clock.instant();
		return menus.findAllByStatusInOrderByIdAsc(List.of(MenuStatus.CANDIDATE)).stream()
				.filter(m -> PromotionRule.evaluate(signals.findAllByMenuId(m.getId()), now).promotable())
				.sorted(Comparator.comparing(Menu::getName))
				.map(m -> new DashboardResponse.PromotableMenu(m.getId(), m.getName()))
				.toList();
	}

	private DashboardResponse.Searches unmatched() {
		List<UnmatchedSearch> unmatched = searches.unmatched();
		int withCandidates = (int) unmatched.stream().filter(s -> !s.candidates().isEmpty()).count();
		return new DashboardResponse.Searches(unmatched.size(), withCandidates);
	}
}
