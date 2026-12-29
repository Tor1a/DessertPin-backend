package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AddressRateLimiterTest {

	private final AddressRateLimiter limiter = new AddressRateLimiter(1);
	private final Instant now = Instant.parse("2026-12-28T03:00:00Z");

	private boolean acquire(String address) {
		return limiter.tryAcquire(address, now, () -> true);
	}

	@Test
	void ipv6IsCountedPer64Prefix() {
		assertThat(acquire("2001:db8:1:2::1")).isTrue();
		assertThat(acquire("2001:db8:1:2:ffff:ffff:ffff:ffff")).isFalse();
		assertThat(acquire("2001:0DB8:0001:0002:0:0:0:9")).isFalse();
		assertThat(acquire("2001:db8:1:3::1")).isTrue();
	}

	@Test
	void ipv4AndUnparsableValuesAreCountedAsIs() {
		assertThat(acquire("198.51.100.1")).isTrue();
		assertThat(acquire("198.51.100.2")).isTrue();
		assertThat(acquire("::ffff:198.51.100.1")).isFalse();
		assertThat(acquire("unknown:value")).isTrue();
		assertThat(acquire("1::2::3")).isTrue();
		assertThat(acquire("1::2::3")).isFalse();
	}
}
