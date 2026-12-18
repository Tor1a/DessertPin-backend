package com.dessertpin.revalidate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// 실제 소켓으로 확인한다. Next.js(Node)는 HTTP/2 업그레이드 헤더(h2c)가 붙은 요청에 응답하지 않고 연결을 끊는다.
class NextPageRevalidatorHttpTest {

	@Test
	void HTTP2_업그레이드_헤더_없이_평문_HTTP1로_호출한다() throws Exception {
		AtomicInteger okCount = new AtomicInteger();
		AtomicInteger dropCount = new AtomicInteger();
		try (ServerSocket server = new ServerSocket(0)) {
			Thread t = Thread.ofVirtual().start(() -> {
				while (!server.isClosed()) {
					try (Socket s = server.accept()) {
						BufferedReader in = new BufferedReader(
								new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
						boolean upgrade = false;
						int length = 0;
						String line;
						while ((line = in.readLine()) != null && !line.isEmpty()) {
							String lower = line.toLowerCase();
							if (lower.startsWith("upgrade:")) upgrade = true;
							if (lower.startsWith("content-length:")) length = Integer.parseInt(line.substring(15).trim());
						}
						if (upgrade) {
							dropCount.incrementAndGet();
							continue; // 응답 없이 연결을 닫는다
						}
						in.skip(length);
						okCount.incrementAndGet(); // 응답을 쓰기 전에 센다(클라이언트가 먼저 검증하는 경합 방지)
						s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
								.getBytes(StandardCharsets.US_ASCII));
					} catch (Exception ignored) {
						// 서버가 닫힐 때의 예외
					}
				}
			});

			NextPageRevalidator revalidator = new NextPageRevalidator(
					new RevalidateProperties("http://localhost:" + server.getLocalPort(), "s3cret"));
			revalidator.revalidate(List.of("/"));

			assertThat(dropCount.get()).as("업그레이드 헤더가 붙은 요청 수").isZero();
			assertThat(okCount.get()).as("성공한 호출 수").isEqualTo(1);
			server.close();
			t.join(2000);
		}
	}
}
