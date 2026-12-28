package com.dessertpin.report;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** 주소마다 최근 1시간에 limit번까지만 허용한다. 서버 한 대의 메모리에서 세고 주소를 저장하지 않는다. */
class AddressRateLimiter {

	private static final Duration WINDOW = Duration.ofHours(1);

	private final int limit;
	private final Map<String, Deque<Instant>> hits = new HashMap<>();

	AddressRateLimiter(int limit) {
		this.limit = limit;
	}

	/**
	 * 주소 한도가 남았고 next도 허용하면 한 번으로 센다. next에서 막힌 요청은 남기지 않으므로,
	 * next가 전체 한도이면 기억하는 주소 수도 그 한도를 넘지 않는다.
	 */
	synchronized boolean tryAcquire(String address, Instant now, BooleanSupplier next) {
		Instant expired = now.minus(WINDOW);
		hits.values().removeIf(times -> {
			while (!times.isEmpty() && !times.peekFirst().isAfter(expired)) {
				times.pollFirst();
			}
			return times.isEmpty();
		});
		Deque<Instant> times = hits.get(address);
		if ((times != null && times.size() >= limit) || !next.getAsBoolean()) {
			return false;
		}
		hits.computeIfAbsent(address, key -> new ArrayDeque<>()).addLast(now);
		return true;
	}
}
