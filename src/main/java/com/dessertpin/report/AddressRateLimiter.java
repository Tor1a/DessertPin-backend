package com.dessertpin.report;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** 주소(IPv6은 /64 대역)마다 최근 1시간에 limit번까지만 허용한다. 서버 한 대의 메모리에서 세고 주소를 저장하지 않는다. */
class AddressRateLimiter {

	private static final Duration WINDOW = Duration.ofHours(1);

	private static final Pattern IPV6_LITERAL = Pattern.compile("[0-9a-fA-F]*:[0-9a-fA-F:.]*");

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
		String subscriber = key(address);
		Deque<Instant> times = hits.get(subscriber);
		if ((times != null && times.size() >= limit) || !next.getAsBoolean()) {
			return false;
		}
		hits.computeIfAbsent(subscriber, key -> new ArrayDeque<>()).addLast(now);
		return true;
	}

	/** IPv6은 가입자 한 곳이 /64를 통째로 받으므로 앞 64비트로 센다. */
	private static String key(String address) {
		// IPv6 표기 모양만 해석한다. 다른 값을 InetAddress에 넘기면 이름 조회를 할 수 있다.
		if (!IPV6_LITERAL.matcher(address).matches()) {
			return address;
		}
		try {
			InetAddress parsed = InetAddress.getByName(address);
			// IPv4를 감싼 표기(::ffff:a.b.c.d)는 IPv4로 해석되므로 같은 IPv4와 함께 센다.
			return parsed instanceof Inet6Address
					? HexFormat.of().formatHex(parsed.getAddress(), 0, 8) + "/64"
					: parsed.getHostAddress();
		}
		catch (UnknownHostException e) {
			return address;
		}
	}
}
