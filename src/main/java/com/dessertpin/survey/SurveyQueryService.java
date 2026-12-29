package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.store.Store;
import com.dessertpin.survey.SurveyQueryRepository.LatestCheckRow;
import com.dessertpin.survey.dto.SurveyCounts;
import com.dessertpin.survey.dto.SurveyResponse;
import com.dessertpin.survey.dto.SurveyResponse.LatestCheck;
import com.dessertpin.survey.dto.SurveyResponse.Listing;
import com.dessertpin.survey.dto.SurveyResponse.MenuColumn;
import com.dessertpin.survey.dto.SurveyResponse.Recheck;
import com.dessertpin.survey.dto.SurveyResponse.StoreRow;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SurveyQueryService {

	private final SurveyQueryRepository repository;

	private final Clock clock;

	private final StoreRecheckRepository recheckRepository;

	/** due가 true면 기한 지난 매장과 재확인이 있는 매장만 담는다. counts는 항상 거르기 전 기준이다. */
	public SurveyResponse survey(Integer areaId, boolean due) {
		List<MenuColumn> menus = repository.findSurveyMenus().stream().map(SurveyQueryService::column).toList();
		List<Store> all = surveyableStores(areaId);
		Instant now = clock.instant();
		SurveyCounts counts = count(all, now);
		// 오래된 순으로 읽으므로 매장별 첫 항목이 가장 오래된 요청이다.
		Map<UUID, List<Recheck>> rechecks = recheckRepository.findOpen().stream()
				.collect(Collectors.groupingBy(StoreRecheckRepository.Recheck::storeId, Collectors.mapping(
						r -> new Recheck(r.menuId(), r.menuName(), r.kind(), r.requestedAt()), Collectors.toList())));
		List<Store> stores = recheckFirst(byDueDate(all).stream()
				.filter(s -> !due || SurveyDue.isDue(s, now) || rechecks.containsKey(s.getId()))
				.toList(), rechecks);
		if (stores.isEmpty()) {
			return new SurveyResponse(menus, List.of(), counts);
		}
		List<UUID> ids = stores.stream().map(Store::getId).toList();

		Map<UUID, Map<String, LatestCheck>> results = new HashMap<>();
		for (LatestCheckRow row : repository.findLatestChecks(ids)) {
			results.computeIfAbsent(row.getStoreId(), k -> new LinkedHashMap<>())
					.put(String.valueOf(row.getMenuId()),
							new LatestCheck(CheckResult.valueOf(row.getResult()), row.getCheckedAt()));
		}
		Map<UUID, List<Listing>> listings = new HashMap<>();
		for (StoreMenu sm : repository.findDefaultListings(ids)) {
			listings.computeIfAbsent(sm.getStoreId(), k -> new ArrayList<>()).add(new Listing(sm.getId(),
					sm.getMenuId(), sm.isActive(), sm.getHiddenReason(), sm.getLastVerifiedAt(), sm.getPurchaseMode(),
					sm.getSaleNote()));
		}

		List<StoreRow> rows = stores.stream()
				.map(s -> row(s, results, listings, rechecks.getOrDefault(s.getId(), List.of())))
				.toList();
		return new SurveyResponse(menus, rows, counts);
	}

	/** 조사 대상 매장 수와 기한 지난 매장 목록. 둘은 같은 조회 결과와 같은 시각을 기준으로 한다. */
	public record DueSummary(SurveyCounts counts, List<Store> dueStores) {
	}

	/** areaId가 null이면 전체 상권. */
	public DueSummary dueSummary(Integer areaId) {
		List<Store> all = surveyableStores(areaId);
		Instant now = clock.instant();
		return new DueSummary(count(all, now), due(all, now));
	}

	/** 기한 지난 조사 대상 매장. areaId가 null이면 전체 상권. */
	public List<Store> dueStores(Integer areaId) {
		return dueSummary(areaId).dueStores();
	}

	/** 조사 대상 매장 수. areaId가 null이면 전체 상권. */
	public SurveyCounts counts(Integer areaId) {
		return dueSummary(areaId).counts();
	}

	private List<Store> surveyableStores(Integer areaId) {
		return areaId == null ? repository.findSurveyableStores() : repository.findSurveyableStoresInArea(areaId);
	}

	// 미조사 매장(등록 순)이 먼저, 그다음 조사 기한이 이른 순. 정렬은 안정적이라 같은 기한은 등록 순을 지킨다.
	private static List<Store> byDueDate(List<Store> stores) {
		return stores.stream()
				.sorted(Comparator.comparing(SurveyDue::dueAt, Comparator.nullsFirst(Comparator.naturalOrder())))
				.toList();
	}

	// 재확인이 있는 매장이 요청이 오래된 순으로 맨 위. 나머지는 받은 순서를 지킨다.
	private static List<Store> recheckFirst(List<Store> stores, Map<UUID, List<Recheck>> rechecks) {
		return stores.stream()
				.sorted(Comparator.comparing(
						s -> rechecks.containsKey(s.getId()) ? rechecks.get(s.getId()).getFirst().requestedAt() : null,
						Comparator.nullsLast(Comparator.<Instant>naturalOrder())))
				.toList();
	}

	private static List<Store> due(List<Store> stores, Instant now) {
		return byDueDate(stores).stream().filter(s -> SurveyDue.isDue(s, now)).toList();
	}

	private static SurveyCounts count(List<Store> stores, Instant now) {
		int unchecked = 0;
		int overdue = 0;
		for (Store store : stores) {
			if (store.getLastCheckedAt() == null) {
				unchecked++;
			} else if (SurveyDue.isDue(store, now)) {
				overdue++;
			}
		}
		return new SurveyCounts(unchecked, overdue, stores.size());
	}

	private static MenuColumn column(Menu m) {
		return new MenuColumn(m.getId(), m.getName(), m.getStatus().name());
	}

	private static StoreRow row(Store s, Map<UUID, Map<String, LatestCheck>> results,
			Map<UUID, List<Listing>> listings, List<Recheck> rechecks) {
		return new StoreRow(s.getId(), s.getName(), s.getInstagramHandle(), s.getCheckTier().name(),
				s.getLastCheckedAt(), s.getLastPartialCheckedAt(), SurveyDue.dueAt(s),
				results.getOrDefault(s.getId(), Map.of()), listings.getOrDefault(s.getId(), List.of()),
				rechecks);
	}
}
