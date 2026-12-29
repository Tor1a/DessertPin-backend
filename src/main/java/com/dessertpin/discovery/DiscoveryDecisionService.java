package com.dessertpin.discovery;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuTermService;
import com.dessertpin.menu.TermRelation;
import com.dessertpin.search.decision.SearchDecisionAction;
import com.dessertpin.search.decision.SearchDecisionService;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영자 결정. 행을 잠근 채 PENDING일 때만 진행하고, 실패하면 메뉴·표기 변경까지 모두 되돌린다. */
@Service
@RequiredArgsConstructor
public class DiscoveryDecisionService {

	private final DiscoveryTermRepository terms;
	private final MenuService menuService;
	private final MenuTermService menuTermService;
	private final SearchDecisionService searchDecisions;
	private final Clock clock;

	@Transactional
	public Integer register(Long id, String name, String slug) {
		DiscoveryTerm term = lockPending(id);
		Menu menu = menuService.create(name, slug);
		if (!MenuTermService.normalize(name).equals(MenuTermService.normalize(term.getTerm()))) {
			menuTermService.add(menu.getId(), term.getTerm(), TermRelation.ALIAS);
		}
		term.decide(Decision.REGISTERED, menu.getId(), Instant.now(clock));
		searchDecisions.recordFromDiscovery(term.getTerm(), SearchDecisionAction.REGISTERED, menu.getId());
		return menu.getId();
	}

	@Transactional
	public Integer merge(Long id, Integer menuId) {
		DiscoveryTerm term = lockPending(id);
		menuTermService.add(menuId, term.getTerm(), TermRelation.ALIAS);
		term.decide(Decision.MERGED, menuId, Instant.now(clock));
		searchDecisions.recordFromDiscovery(term.getTerm(), SearchDecisionAction.ALIASED, menuId);
		return menuId;
	}

	@Transactional
	public void dismiss(Long id) {
		lockPending(id).decide(Decision.DISMISSED, null, Instant.now(clock));
	}

	private DiscoveryTerm lockPending(Long id) {
		DiscoveryTerm term = terms.findByIdForUpdate(id).orElseThrow(() -> new DiscoveryNotFoundException(id));
		if (term.getDecision() != Decision.PENDING) {
			throw new DiscoveryAlreadyDecidedException();
		}
		return term;
	}
}
