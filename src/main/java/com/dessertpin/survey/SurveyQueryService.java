package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.store.Store;
import com.dessertpin.survey.SurveyQueryRepository.LatestCheckRow;
import com.dessertpin.survey.dto.SurveyResponse;
import com.dessertpin.survey.dto.SurveyResponse.LatestCheck;
import com.dessertpin.survey.dto.SurveyResponse.Listing;
import com.dessertpin.survey.dto.SurveyResponse.MenuColumn;
import com.dessertpin.survey.dto.SurveyResponse.StoreRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SurveyQueryService {

	private final SurveyQueryRepository repository;

	public SurveyResponse survey(Integer areaId) {
		List<MenuColumn> menus = repository.findSurveyMenus().stream().map(SurveyQueryService::column).toList();
		List<Store> stores = areaId == null ? repository.findSurveyableStores()
				: repository.findSurveyableStoresInArea(areaId);
		if (stores.isEmpty()) {
			return new SurveyResponse(menus, List.of());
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

		// 미조사 매장(등록 순)이 먼저, 그다음 조사 기한이 이른 순. 정렬은 안정적이라 같은 기한은 등록 순을 지킨다.
		List<StoreRow> rows = new ArrayList<>(stores.stream().map(s -> row(s, results, listings)).toList());
		rows.sort(Comparator.comparing(StoreRow::dueAt, Comparator.nullsFirst(Comparator.naturalOrder())));
		return new SurveyResponse(menus, rows);
	}

	private static MenuColumn column(Menu m) {
		return new MenuColumn(m.getId(), m.getName(), m.getStatus().name());
	}

	private static StoreRow row(Store s, Map<UUID, Map<String, LatestCheck>> results,
			Map<UUID, List<Listing>> listings) {
		Instant last = s.getLastCheckedAt();
		Instant due = last == null ? null : last.plus(ListingPolicy.intervalOf(s.getCheckTier()));
		return new StoreRow(s.getId(), s.getName(), s.getInstagramHandle(), s.getCheckTier().name(), last, due,
				results.getOrDefault(s.getId(), Map.of()), listings.getOrDefault(s.getId(), List.of()));
	}
}
