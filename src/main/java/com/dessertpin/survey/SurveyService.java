package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.store.Store;
import com.dessertpin.store.StoreNotFoundException;
import com.dessertpin.store.StoreRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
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

	private final StoreRepository stores;
	private final MenuRepository menus;
	private final StoreMenuRepository storeMenus;
	private final MenuCheckRepository checks;
	private final Clock clock;
	private final ApplicationEventPublisher events;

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
				return new SurveyOutcome(true, 0);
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
			// 직전 판정은 이전 조사에서만 찾는다. 이 조사의 기록은 아래에서 맨 마지막에 넣는다.
			if (apply(storeId, entry, url, base, now, today)) {
				changed.add(menu);
			}
			records.add(MenuCheck.record(sessionId, storeId, menu.getId(), entry.result(), url, now));
		}

		checks.saveAll(records);
		store.markChecked(now);
		publish(changed);
		return new SurveyOutcome(false, records.size());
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
			storeMenus.save(StoreMenu.register(storeId, entry.menuId(), entry.sourceType(), url,
					entry.sourcePublishedAt(), entry.purchaseMode(), entry.saleNote(), today, now));
			return true;
		}
		StoreMenu sm = base.get();
		if (!sm.isActive()) {
			requireEvidence(entry, url, now);
			sm.revive(entry.sourceType(), url, entry.sourcePublishedAt(), now);
			sm.changePurchaseInfo(entry.purchaseMode(), entry.saleNote());
			return true;
		}
		if (entry.sourceType() != null) {
			checkEvidence(entry, url, now, false);
			sm.replaceEvidence(entry.sourceType(), url, entry.sourcePublishedAt());
		}
		sm.changePurchaseInfo(entry.purchaseMode(), entry.saleNote());
		sm.verify(now);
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
			if (publishedAt.isAfter(now)) {
				throw new InvalidSurveyException("근거 게시일이 미래입니다: " + entry.menuId());
			}
			if (checkAge && publishedAt.isBefore(now.minus(Duration.ofDays(ListingPolicy.EVIDENCE_MAX_AGE_DAYS)))) {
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
		events.publishEvent(new PublicContentChangedEvent(pathsOf(changed)));
	}

	static List<String> pathsOf(Iterable<Menu> changed) {
		List<String> paths = new ArrayList<>(List.of("/"));
		for (Menu m : changed) {
			if (m.getStatus().hasPublicPage()) {
				paths.add("/menus/" + m.getSlug());
			}
		}
		return paths;
	}
}
