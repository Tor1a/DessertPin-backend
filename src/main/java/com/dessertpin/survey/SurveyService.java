package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import com.dessertpin.signal.MenuSignalService;
import com.dessertpin.signal.SignalType;
import com.dessertpin.signal.dto.CreateSignalRequest;
import com.dessertpin.store.Store;
import com.dessertpin.store.StoreNotFoundException;
import com.dessertpin.store.StoreRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SurveyService {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	/** CreateSignalRequest의 메모 길이 제한. 서비스끼리의 호출에는 검증이 돌지 않아 직접 맞춘다. */
	private static final int MAX_NOTE = 500;

	private final StoreRepository stores;
	private final MenuRepository menus;
	private final StoreMenuRepository storeMenus;
	private final MenuCheckRepository checks;
	private final SurveyQueryRepository surveyQueries;
	private final StoreRecheckRepository rechecks;
	private final Clock clock;
	private final ApplicationEventPublisher events;
	private final PublicPaths publicPaths;
	private final MenuSignalService signalService;

	/** 매장 한 곳의 조사 한 번을 저장한다. 하나라도 거부되면 아무것도 저장하지 않는다. */
	@Transactional
	public SurveyOutcome submit(UUID storeId, UUID sessionId, List<CheckEntry> entries) {
		if (sessionId == null) {
			throw new InvalidSurveyException("조사 번호가 필요합니다.");
		}
		Store store = stores.findById(storeId).orElseThrow(() -> new StoreNotFoundException(storeId));

		// 이미 기록된 조사 번호: 같은 매장이면 재전송이므로 아무것도 하지 않는다.
		List<UUID> recordedStores = checks.findStoreIdsBySessionId(sessionId);
		if (!recordedStores.isEmpty()) {
			if (recordedStores.stream().allMatch(storeId::equals)) {
				return new SurveyOutcome(true, 0, 0, false);
			}
			throw new CheckSessionConflictException(sessionId);
		}

		if (!store.isSurveyable()) {
			throw new StoreNotSurveyableException(storeId);
		}
		Map<Integer, Menu> menuById = validateEntries(entries);

		Instant now = Instant.now(clock);
		LocalDate today = now.atZone(KST).toLocalDate();
		Set<Menu> changed = new LinkedHashSet<>();
		List<MenuCheck> records = new ArrayList<>();

		for (CheckEntry entry : entries) {
			Menu menu = menuById.get(entry.menuId());
			String url = normalizeUrl(entry.sourceUrl());
			Optional<StoreMenu> base = storeMenus.findByStoreIdAndMenuIdAndDisplayNameIsNull(storeId, menu.getId());
			// 등재하기 전에 본다. 표시 이름이 있는 줄만 있어도 새 출시가 아니다.
			if (isNewLaunch(entry) && storeMenus.existsByStoreIdAndMenuId(storeId, menu.getId())) {
				throw new InvalidSurveyException("이미 판매 기록이 있는 메뉴는 신규 출시로 표시할 수 없습니다: " + menu.getId());
			}
			// 직전 판정은 이전 조사에서만 찾는다. 이 조사의 기록은 아래에서 맨 마지막에 넣는다.
			if (apply(storeId, entry, url, base, now, today)) {
				changed.add(menu);
			}
			records.add(MenuCheck.record(sessionId, storeId, menu.getId(), entry.result(), url, isNewLaunch(entry), now));
		}

		checks.saveAll(records);
		// 결과가 무엇이든(판단 불가 포함) 이번에 저장한 메뉴의 재확인은 끝난다.
		rechecks.clear(storeId, menuById.keySet());
		int supplySignals = addSupplySignals(store, entries, now);
		// 화면에 보인 메뉴가 아니라 저장 시점의 조사 대상 메뉴로 판정한다.
		boolean fullSurvey = coversAllSurveyMenus(menuById.keySet());
		if (fullSurvey) {
			store.markChecked(now);
		} else {
			store.markPartiallyChecked(now);
		}
		publish(changed);
		return new SurveyOutcome(false, records.size(), supplySignals, fullSurvey);
	}

	private boolean coversAllSurveyMenus(Set<Integer> enteredMenuIds) {
		return surveyQueries.findSurveyMenus().stream().map(Menu::getId).allMatch(enteredMenuIds::contains);
	}

	private Map<Integer, Menu> validateEntries(List<CheckEntry> entries) {
		if (entries == null || entries.isEmpty()) {
			throw new InvalidSurveyException("조사 항목이 비어 있습니다.");
		}
		Set<Integer> seen = new HashSet<>();
		for (CheckEntry e : entries) {
			if (e == null || e.menuId() == null || e.result() == null) {
				throw new InvalidSurveyException("메뉴와 결과가 필요합니다.");
			}
			if (!seen.add(e.menuId())) {
				throw new InvalidSurveyException("같은 메뉴가 두 번 들어 있습니다: " + e.menuId());
			}
			if (isNewLaunch(e) && e.result() != CheckResult.FOUND) {
				throw new InvalidSurveyException("신규 출시는 판매 확인에만 표시할 수 있습니다: " + e.menuId());
			}
			normalizeUrl(e.sourceUrl());
		}
		Map<Integer, Menu> found = menus.findAllById(seen).stream()
				.collect(Collectors.toMap(Menu::getId, Function.identity()));
		for (Integer menuId : seen) {
			Menu m = found.get(menuId);
			if (m == null || m.getStatus() == MenuStatus.ARCHIVED) {
				throw new MenuNotTrackedException(menuId);
			}
		}
		return found;
	}

	private static boolean isNewLaunch(CheckEntry entry) {
		return Boolean.TRUE.equals(entry.newLaunch());
	}

	/** 새로 남긴 공급 신호 수를 돌려준다. 같은 매장의 신호가 이미 있는 메뉴는 건너뛴다. */
	private int addSupplySignals(Store store, List<CheckEntry> entries, Instant now) {
		// 신호를 남길 때 메뉴 행을 잠근다. 동시에 들어온 조사끼리 교착하지 않도록 언제나 메뉴 id 순으로 잠근다.
		List<CheckEntry> launches = entries.stream()
				.filter(SurveyService::isNewLaunch)
				.sorted(Comparator.comparing(CheckEntry::menuId))
				.toList();
		int added = 0;
		for (CheckEntry entry : launches) {
			if (signalService.addIfAbsent(entry.menuId(), supplySignal(store, entry, now)).isPresent()) {
				added++;
			}
		}
		return added;
	}

	private CreateSignalRequest supplySignal(Store store, CheckEntry entry, Instant now) {
		SourceType source = entry.sourceType();
		// 점주가 보낸 링크는 공개 근거가 아니므로 옮기지 않는다.
		String evidenceUrl = source == SourceType.OWNER_SUBMISSION ? null : normalizeUrl(entry.sourceUrl());
		Instant observedAt = source == SourceType.PUBLIC_POST ? entry.sourcePublishedAt() : now;
		return new CreateSignalRequest(SignalType.SUPPLY, supplySourceKey(store.getId()), evidenceUrl,
				supplyNote(store.getName(), source), observedAt);
	}

	static String supplySourceKey(UUID storeId) {
		return "store:" + storeId.toString().toLowerCase(Locale.ROOT);
	}

	private static String supplyNote(String storeName, SourceType source) {
		String head = "조사에서 신규 출시 확인 · ";
		String tail = " · " + switch (source) {
			case PUBLIC_POST -> "공개 게시물";
			case OWNER_SUBMISSION -> "점주 제출";
			case VISIT -> "방문 확인";
		};
		int room = MAX_NOTE - head.length() - tail.length();
		return head + (storeName.length() > room ? storeName.substring(0, room) : storeName) + tail;
	}

	/** 판매 관계를 만들거나 바꿨으면 true. */
	private boolean apply(UUID storeId, CheckEntry entry, String url, Optional<StoreMenu> base, Instant now,
			LocalDate today) {
		switch (entry.result()) {
			case FOUND -> {
				return applyFound(storeId, entry, url, base, now, today);
			}
			case NOT_FOUND -> {
				if (base.isPresent() && base.get().isListed() && previousWasNotFound(storeId, entry.menuId())) {
					base.get().hideStale(now);
					return true;
				}
				return false;
			}
			case ENDED -> {
				if (base.isPresent() && base.get().isActive()) {
					base.get().end();
					return true;
				}
				return false;
			}
			default -> {
				return false;
			}
		}
	}

	private boolean applyFound(UUID storeId, CheckEntry entry, String url, Optional<StoreMenu> base, Instant now,
			LocalDate today) {
		if (base.isEmpty()) {
			requireEvidence(entry, url, now);
			StoreMenu created = StoreMenu.register(storeId, entry.menuId(), entry.sourceType(), url,
					entry.sourcePublishedAt(), entry.purchaseMode(), entry.saleNote(), today, now);
			created.markManual();
			storeMenus.save(created);
			return true;
		}
		StoreMenu sm = base.get();
		if (!sm.isActive()) {
			requireEvidence(entry, url, now);
			sm.revive(entry.sourceType(), url, entry.sourcePublishedAt(), now);
			sm.changePurchaseInfo(entry.purchaseMode(), entry.saleNote());
			sm.markManual();
			return true;
		}
		if (entry.sourceType() != null) {
			checkEvidence(entry, url, now, false);
			sm.replaceEvidence(entry.sourceType(), url, entry.sourcePublishedAt());
		}
		sm.changePurchaseInfo(entry.purchaseMode(), entry.saleNote());
		sm.verify(now);
		sm.markManual();
		return true;
	}

	private boolean previousWasNotFound(UUID storeId, Integer menuId) {
		return checks.findFirstByStoreIdAndMenuIdAndResultNotOrderByCheckedAtDescIdDesc(storeId, menuId,
				CheckResult.INCONCLUSIVE).map(c -> c.getResult() == CheckResult.NOT_FOUND).orElse(false);
	}

	/** 새로 등재하거나 되살릴 때의 근거 검사. 공개 게시물은 30일 이내여야 한다. */
	private void requireEvidence(CheckEntry entry, String url, Instant now) {
		checkEvidence(entry, url, now, true);
	}

	private void checkEvidence(CheckEntry entry, String url, Instant now, boolean checkAge) {
		if (entry.sourceType() == null) {
			throw new EvidenceRequiredException(entry.menuId());
		}
		if (entry.sourceType() == SourceType.PUBLIC_POST) {
			Instant publishedAt = entry.sourcePublishedAt();
			if (url == null || publishedAt == null) {
				throw new EvidenceRequiredException(entry.menuId());
			}
			// 게시물이 올라온 날(한국 날짜)로 견준다. 화면은 게시일을 한국 자정으로 보낸다.
			LocalDate postDay = publishedAt.atZone(KST).toLocalDate();
			LocalDate today = now.atZone(KST).toLocalDate();
			if (postDay.isAfter(today)) {
				throw new InvalidSurveyException("근거 게시일이 미래입니다: " + entry.menuId());
			}
			if (checkAge && postDay.isBefore(today.minusDays(ListingPolicy.EVIDENCE_MAX_AGE_DAYS))) {
				throw new EvidenceTooOldException(entry.menuId());
			}
		}
	}

	/** 빈 문자열은 없는 값으로 보고, http(s)가 아니면 거부한다. */
	static String normalizeUrl(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String url = raw.strip();
		String lower = url.toLowerCase();
		if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
			throw new InvalidSurveyException("링크는 http:// 또는 https://로 시작해야 합니다.");
		}
		return url;
	}

	private void publish(Set<Menu> changed) {
		if (changed.isEmpty()) {
			return;
		}
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(changed)));
	}
}
