package com.dessertpin.search.decision;

import com.dessertpin.discovery.Decision;
import com.dessertpin.discovery.DiscoveryTerm;
import com.dessertpin.discovery.DiscoveryTermRepository;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.menu.MenuTermRepository;
import com.dessertpin.menu.MenuTermService;
import com.dessertpin.menu.TermRelation;
import com.dessertpin.search.SearchService;
import com.dessertpin.signal.MenuSignalService;
import com.dessertpin.signal.SignalType;
import com.dessertpin.signal.dto.CreateSignalRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결과 없는 검색어의 운영자 처리. 실패하면 처리 기록과 메뉴·표기·신호 변경까지 모두 되돌린다.
 * 발견 단어 처리 서비스가 이 서비스를 쓰므로, 여기서는 발견 단어를 저장소로 직접 다룬다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SearchDecisionService {

	private final SearchDecisionRepository decisions;
	private final DiscoveryTermRepository discoveryTerms;
	private final MenuRepository menus;
	private final MenuTermRepository menuTerms;
	private final MenuService menuService;
	private final MenuTermService menuTermService;
	private final MenuSignalService signalService;
	private final Clock clock;

	@Transactional
	public SearchDecisionResponse decide(SearchDecisionRequest request) {
		String query = normalize(request.query());
		SearchDecisionAction action = request.action();
		Instant now = Instant.now(clock);
		// 발견 단어 처리와 같은 순서(발견 단어 → 처리 기록)로 잠가 서로 교착하지 않게 한다.
		DiscoveryTerm term = discoveryTerms.findByTermForUpdate(query).orElse(null);
		int searches = searches(query, now);
		if (decisions.claim(query, action.name(), searches, now) == 0) {
			throw SearchDecisionException.alreadyDecided();
		}
		Integer menuId = switch (action) {
			case REGISTERED -> register(query, request.name(), request.slug());
			case ALIASED -> alias(query, request.menuId());
			case EVIDENCE -> addEvidence(query, request.menuId(), searches, now);
			case DISMISSED -> null;
		};
		if (menuId != null) {
			decisions.linkMenu(query, menuId);
		}
		boolean named = action == SearchDecisionAction.REGISTERED || action == SearchDecisionAction.ALIASED;
		if (named && term != null && term.getDecision() == Decision.PENDING) {
			// 위에서 검색어가 이 메뉴의 표기가 됐으므로 별칭은 더 넣지 않는다.
			term.decide(Decision.MERGED, menuId, now);
		}
		return responses(List.of(decisions.findById(query).orElseThrow())).getFirst();
	}

	/** 발견 단어를 등록·병합했을 때, 같은 글자의 결과 없는 검색어도 처리한 것으로 남긴다. 기존 기록은 그대로 둔다. */
	@Transactional
	public void recordFromDiscovery(String term, SearchDecisionAction action, Integer menuId) {
		String query = MenuTermService.normalize(term);
		Instant now = Instant.now(clock);
		int searches = searches(query, now);
		if (searches > 0 && decisions.claim(query, action.name(), searches, now) > 0) {
			decisions.linkMenu(query, menuId);
		}
	}

	public List<SearchDecisionResponse> recent() {
		return responses(decisions.findTop50ByOrderByDecidedAtDescQueryNormalizedAsc());
	}

	/** 처리 기록만 지운다. 만든 메뉴·별칭·신호는 그대로 둔다. */
	@Transactional
	public void undo(String raw) {
		if (decisions.deleteByQuery(normalize(raw)) == 0) {
			throw SearchDecisionException.notFound();
		}
	}

	/** 처리와 되돌리기에 함께 적용하는 검색어 제약. PostgreSQL이 받지 못하는 NUL 문자도 거른다. */
	private static String normalize(String raw) {
		if (raw.length() > SearchDecisionRequest.MAX_QUERY_LENGTH || raw.indexOf('\0') >= 0) {
			throw SearchDecisionException.invalidQuery();
		}
		return MenuTermService.normalize(raw);
	}

	private int searches(String query, Instant now) {
		return decisions.countUnmatchedSearches(query, now.minus(SearchService.UNMATCHED_WINDOW));
	}

	private Integer register(String query, String name, String slug) {
		if (slug == null) {
			throw SearchDecisionException.missing("slug");
		}
		String menuName = name == null || name.isEmpty() ? query : name;
		Menu menu = menuService.create(menuName, slug);
		if (!MenuTermService.normalize(menuName).equals(query)) {
			menuTermService.add(menu.getId(), query, TermRelation.ALIAS);
		}
		return menu.getId();
	}

	private Integer alias(String query, Integer menuId) {
		if (requireMenu(menuId).getStatus() == MenuStatus.ARCHIVED) {
			throw SearchDecisionException.invalidAliasTarget();
		}
		if (!menuTerms.existsByMenuIdAndTermNormalizedAndRelation(menuId, query, TermRelation.ALIAS)) {
			menuTermService.add(menuId, query, TermRelation.ALIAS);
		}
		return menuId;
	}

	/** 같은 날의 내부 수요가 이미 있으면 신호는 더 남기지 않고 검색어만 처리한다. */
	private Integer addEvidence(String query, Integer menuId, int searches, Instant now) {
		if (requireMenu(menuId).getStatus() != MenuStatus.CANDIDATE) {
			throw SearchDecisionException.notACandidate();
		}
		signalService.addIfAbsent(menuId, new CreateSignalRequest(SignalType.INTERNAL_DEMAND, null, null,
				"검색어 '" + query + "' " + searches + "회(최근 30일)", now));
		return menuId;
	}

	private Menu requireMenu(Integer menuId) {
		if (menuId == null) {
			throw SearchDecisionException.missing("menuId");
		}
		return menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
	}

	private List<SearchDecisionResponse> responses(List<SearchDecision> found) {
		Map<Integer, String> names = menus
				.findAllById(found.stream().map(SearchDecision::getMenuId).filter(Objects::nonNull).toList())
				.stream()
				.collect(Collectors.toMap(Menu::getId, Menu::getName));
		return found.stream()
				.map(d -> new SearchDecisionResponse(d.getQueryNormalized(), d.getAction(), d.getMenuId(),
						d.getMenuId() == null ? null : names.get(d.getMenuId()), d.getSearchesAtDecision(),
						d.getDecidedAt()))
				.toList();
	}
}
