package com.dessertpin.report;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClientAddressTest {

	@ParameterizedTest
	@ValueSource(strings = { "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.0.10", "0:0:0:0:0:0:0:1", "fd00::1" })
	void forwardedForUsedBehindProxy(String proxy) {
		assertThat(ClientAddress.resolve(proxy, "198.51.100.7")).isEqualTo("198.51.100.7");
	}

	@Test
	void rightmostEntryWinsOverSpoofedLeftmost() {
		assertThat(ClientAddress.resolve("127.0.0.1", "192.0.2.66, 198.51.100.7")).isEqualTo("198.51.100.7");
		assertThat(ClientAddress.resolve("10.0.0.1", " 192.0.2.1 ,192.0.2.2 ,  198.51.100.7  "))
				.isEqualTo("198.51.100.7");
	}

	@ParameterizedTest
	@ValueSource(strings = { "203.0.113.5", "172.32.0.1", "2001:db8::1" })
	void spoofedForwardedForIgnoredFromPublicAddress(String remote) {
		assertThat(ClientAddress.resolve(remote, "198.51.100.7")).isEqualTo(remote);
	}

	@Test
	void remoteAddressWhenForwardedForMissingOrBlank() {
		assertThat(ClientAddress.resolve("127.0.0.1", null)).isEqualTo("127.0.0.1");
		assertThat(ClientAddress.resolve("127.0.0.1", "  ")).isEqualTo("127.0.0.1");
		assertThat(ClientAddress.resolve("127.0.0.1", "192.0.2.1, ")).isEqualTo("127.0.0.1");
	}
}
