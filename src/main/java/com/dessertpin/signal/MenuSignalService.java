package com.dessertpin.signal;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.signal.dto.CreateSignalRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuSignalService {

	private static final int MAX_SOURCE_KEY = 200;

	private final MenuSignalRepository signals;
	private final MenuRepository menus;
	private final Clock clock;

	@Transactional
	public MenuSignal add(Integer menuId, CreateSignalRequest request) {
		Menu menu = menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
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
		MenuSignal saved = signals.saveAndFlush(MenuSignal.of(menuId, request.signalType(), sourceKey,
				request.evidenceUrl(), request.note(), request.observedAt()));
		refreshFirstSignalAt(menu);
		return saved;
	}

	@Transactional
	public void remove(Integer menuId, Long signalId) {
		Menu menu = menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
		MenuSignal signal = signals.findByIdAndMenuId(signalId, menuId)
				.orElseThrow(() -> new SignalNotFoundException(signalId));
		signals.delete(signal);
		signals.flush();
		refreshFirstSignalAt(menu);
	}

	private void refreshFirstSignalAt(Menu menu) {
		menu.changeFirstSignalAt(signals.findEarliestObservedAt(menu.getId()).orElse(null));
	}
}
