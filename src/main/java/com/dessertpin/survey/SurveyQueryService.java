package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.store.CheckTier;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

	/** due가 true면 할 일 매장만 담는다. counts는 항상 거르기 전 기준이다. */
	public SurveyResponse survey(Integer areaId, boolean due) {
		List<MenuColumn> menus = repository.findSurveyMenus().stream().map(SurveyQueryService::column).toList();
		Todo todo = todo(areaId);
		List<Store> stores = due ? todo.todoStores() : todo.ordered();
		if (stores.isEmpty()) {
			return new SurveyResponse(menus, List.of(), todo.counts());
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
					sm.getSaleNote(), sm.getVerifiedBy()));
		}

		List<StoreRow> rows = stores.stream()
				.map(s -> row(s, results, listings, todo.rechecks().getOrDefault(s.getId(), List.of()),
						todo.reasons().getOrDefault(s.getId(), List.of())))
				.toList();
		return new SurveyResponse(menus, rows, todo.counts());
	}

	/** 조사 대상 매장 수와 할 일 매장 목록(조사 화면의 할 일 보기와 같은 순서). 둘은 같은 조회 결과와 같은 시각을 기준으로 한다. */
	public record TodoSummary(SurveyCounts counts, List<Store> todoStores) {
	}

	/** areaId가 null이면 전체 상권. */
	public TodoSummary todoSummary(Integer areaId) {
		Todo todo = todo(areaId);
		return new TodoSummary(todo.counts(), todo.todoStores());
	}

	/** ordered는 조사 대상 전체를 화면 순서로, todoStores는 그중 할 일만. reasons에는 할 일 매장만 들어 있다. */
	private record Todo(SurveyCounts counts, List<Store> ordered, List<Store> todoStores,
			Map<UUID, List<Recheck>> rechecks, Map<UUID, List<TodoReason>> reasons) {
	}

	private Todo todo(Integer areaId) {
		List<Store> all = surveyableStores(areaId);
		Instant now = clock.instant();
		// 오래된 순으로 읽으므로 매장별 첫 항목이 가장 오래된 요청이다.
		Map<UUID, List<Recheck>> rechecks = recheckRepository.findOpen().stream()
				.collect(Collectors.groupingBy(StoreRecheckRepository.Recheck::storeId, Collectors.mapping(
						r -> new Recheck(r.menuId(), r.menuName(), r.kind(), r.requestedAt()), Collectors.toList())));
		Set<UUID> autoHidden = new HashSet<>(
				repository.findAutoHiddenTodoStoreIds(now.minus(ListingPolicy.AUTO_HIDDEN_TODO_WINDOW)));
		Map<UUID, List<TodoReason>> reasons = new HashMap<>();
		for (Store store : all) {
			List<TodoReason> r = todoReasons(store, now, autoHidden, rechecks);
			if (!r.isEmpty()) {
				reasons.put(store.getId(), r);
			}
		}
		List<Store> ordered = recheckFirst(byDueDate(all), rechecks);
		List<Store> todoStores = ordered.stream().filter(s -> reasons.containsKey(s.getId())).toList();
		return new Todo(count(all, now, reasons.size()), ordered, todoStores, rechecks, reasons);
	}

	private static List<TodoReason> todoReasons(Store store, Instant now, Set<UUID> autoHidden,
			Map<UUID, List<Recheck>> rechecks) {
		List<TodoReason> reasons = new ArrayList<>(3);
		if (autoHidden.contains(store.getId())) {
			reasons.add(TodoReason.AUTO_HIDDEN);
		}
		if (rechecks.containsKey(store.getId())) {
			reasons.add(TodoReason.REPORT);
		}
		if (store.getCheckTier() == CheckTier.FREQUENT && SurveyDue.isDue(store, now)) {
			reasons.add(TodoReason.FREQUENT);
		}
		return reasons;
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

	private static SurveyCounts count(List<Store> stores, Instant now, int todo) {
		int unchecked = 0;
		int overdue = 0;
		for (Store store : stores) {
			if (store.getLastCheckedAt() == null) {
				unchecked++;
			} else if (SurveyDue.isDue(store, now)) {
				overdue++;
			}
		}
		return new SurveyCounts(unchecked, overdue, stores.size(), todo);
	}

	private static MenuColumn column(Menu m) {
		return new MenuColumn(m.getId(), m.getName(), m.getStatus().name());
	}

	private static StoreRow row(Store s, Map<UUID, Map<String, LatestCheck>> results,
			Map<UUID, List<Listing>> listings, List<Recheck> rechecks, List<TodoReason> todoReasons) {
		return new StoreRow(s.getId(), s.getName(), s.getInstagramHandle(), s.getCheckTier().name(),
				s.getLastCheckedAt(), s.getLastPartialCheckedAt(), SurveyDue.dueAt(s),
				results.getOrDefault(s.getId(), Map.of()), listings.getOrDefault(s.getId(), List.of()),
				rechecks, todoReasons);
	}
}
