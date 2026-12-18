package com.dessertpin.revalidate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class RevalidateListener {

	private final PageRevalidator revalidator;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(PublicContentChangedEvent event) {
		try {
			revalidator.revalidate(event.paths());
		} catch (Exception e) {
			log.error("페이지 재생성 중 예외: paths={}, cause={}", event.paths(), e.getClass().getSimpleName());
		}
	}
}
