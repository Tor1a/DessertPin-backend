package com.dessertpin.signal;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.signal.dto.CreateSignalRequest;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuSignalService {

	private static final int MAX_SOURCE_KEY = 200;

	private final MenuSignalRepository signals;
	private final MenuRepository menus;
	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final EntityManager entityManager;

	/** 같은 근거의 신호가 이미 있으면 DuplicateSignalException. */
	@Transactional
	public MenuSignal add(Integer menuId, CreateSignalRequest request) {
		Menu menu = lockMenu(menuId);
		MenuSignal candidate = candidate(menuId, request);
		findDuplicate(candidate).ifPresent(existing -> {
			throw new DuplicateSignalException(existing);
		});
		return save(menu, candidate);
	}

	/** 자동 기록용. 같은 근거의 신호가 이미 있으면 저장하지 않고 empty. 검증 오류는 add와 같이 예외. */
	@Transactional
	public Optional<MenuSignal> addIfAbsent(Integer menuId, CreateSignalRequest request) {
		Menu menu = lockMenu(menuId);
		MenuSignal candidate = candidate(menuId, request);
		if (findDuplicate(candidate).isPresent()) {
			return Optional.empty();
		}
		return Optional.of(save(menu, candidate));
	}

	private MenuSignal candidate(Integer menuId, CreateSignalRequest request) {
		String sourceKey = request.sourceKey() == null ? null : request.sourceKey().trim().toLowerCase(Locale.ROOT);
		if (sourceKey != null && sourceKey.isEmpty()) {
			sourceKey = null;
		}
		if (request.signalType().needsSourceKey() && sourceKey == null) {
			throw new InvalidSignalException("이 종류의 신호에는 출처가 필요합니다.");
		}
		if (sourceKey != null && sourceKey.length() > MAX_SOURCE_KEY) {
			throw new InvalidSignalException("출처는 " + MAX_SOURCE_KEY + "자까지 입력할 수 있습니다.");
		}
		if (request.observedAt().isAfter(Instant.now(clock))) {
			throw new InvalidSignalException("관찰 시각은 지금보다 미래일 수 없습니다.");
		}
		return MenuSignal.of(menuId, request.signalType(), sourceKey, request.evidenceUrl(), request.note(),
				request.observedAt());
	}

	private Optional<MenuSignal> findDuplicate(MenuSignal candidate) {
		return PromotionRule.findDuplicate(signals.findAllByMenuId(candidate.getMenuId()), candidate);
	}

	private MenuSignal save(Menu menu, MenuSignal candidate) {
		MenuSignal saved = signals.saveAndFlush(candidate);
		refreshFirstSignalAt(menu);
		return saved;
	}

	@Transactional
	public void remove(Integer menuId, Long signalId) {
		Menu menu = lockMenu(menuId);
		MenuSignal signal = signals.findByIdAndMenuId(signalId, menuId)
				.orElseThrow(() -> new SignalNotFoundException(signalId));
		signals.delete(signal);
		signals.flush();
		refreshFirstSignalAt(menu);
	}

	/**
	 * 같은 메뉴의 신호 저장·삭제를 한 줄로 세운다. 잠근 뒤에 읽어야 앞선 트랜잭션의 결과가 보인다.
	 * 조사 저장은 메뉴를 참조하는 행을 먼저 넣어 외래 키의 key share 잠금을 쥔 채 여기에 온다.
	 * for update는 그 잠금과 충돌해 동시 조사끼리 교착하므로 for no key update로 잠근다.
	 */
	private Menu lockMenu(Integer menuId) {
		if (jdbc.queryForList("select id from menus where id = ? for no key update", Integer.class, menuId).isEmpty()) {
			throw new MenuNotFoundException(menuId);
		}
		Menu menu = menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
		// 호출한 쪽에서 잠금 전에 읽어 둔 값이 남아 있으면, 저장할 때 그사이의 변경을 되돌리게 된다.
		entityManager.refresh(menu);
		return menu;
	}

	private void refreshFirstSignalAt(Menu menu) {
		menu.changeFirstSignalAt(signals.findEarliestObservedAt(menu.getId()).orElse(null));
	}
}
