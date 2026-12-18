package com.dessertpin.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** 실제 내장 서버로 호출해 /error 포워드까지 거치는 경로를 확인한다(MockMvc는 포워드를 하지 않는다). */
class ErrorDispatchTest extends IntegrationTest {

	@LocalServerPort
	int port;

	HttpClient client = HttpClient.newHttpClient();

	HttpResponse<String> send(HttpRequest.Builder b) throws Exception {
		return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
	}

	URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	@Test
	void 컨트롤러_없는_공개_경로는_404() throws Exception {
		HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/public/__none__")));
		assertThat(r.statusCode()).isEqualTo(404);
	}

	@Test
	void 미인증_me는_401_JSON() throws Exception {
		HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/admin/me")));
		assertThat(r.statusCode()).isEqualTo(401);
		assertThat(r.body()).contains("\"code\":\"UNAUTHENTICATED\"");
	}

	@Test
	void 깨진_JSON_로그인은_400_VALIDATION_FAILED() throws Exception {
		HttpResponse<String> csrf = send(HttpRequest.newBuilder(uri("/api/admin/csrf")));
		String token = csrf.headers().allValues("Set-Cookie").stream()
				.filter(c -> c.startsWith("XSRF-TOKEN="))
				.map(c -> c.substring("XSRF-TOKEN=".length(), c.indexOf(';')))
				.findFirst().orElseThrow();
		HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/admin/login"))
				.header("Cookie", "XSRF-TOKEN=" + token)
				.header("X-XSRF-TOKEN", token)
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString("{not json")));
		assertThat(r.statusCode()).isEqualTo(400);
		assertThat(r.body()).contains("\"code\":\"VALIDATION_FAILED\"");
	}
}
