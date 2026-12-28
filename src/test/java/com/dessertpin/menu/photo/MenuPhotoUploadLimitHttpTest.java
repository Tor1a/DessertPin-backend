package com.dessertpin.menu.photo;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/** MockMvc는 서블릿 컨테이너의 multipart 크기 제한을 거치지 않으므로 실제 HTTP로 확인한다. */
class MenuPhotoUploadLimitHttpTest extends IntegrationTest {

	private static final String BOUNDARY = "photo-boundary";

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	private final CookieManager cookies = new CookieManager();
	private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies)
			.version(HttpClient.Version.HTTP_1_1).build();

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		send(request("/api/admin/login").header("Content-Type", "application/json")
				.header("X-XSRF-TOKEN", csrf())
				.POST(BodyPublishers.ofString("{\"username\":\"admin\",\"password\":\"test-password\"}")));
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return client.send(request.build(), BodyHandlers.ofString());
	}

	private String csrf() throws Exception {
		send(request("/api/admin/csrf"));
		return cookies.getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
				.findFirst().orElseThrow().getValue();
	}

	private static BodyPublisher form(int fileSize) throws IOException {
		byte[] file = MenuPhotoApiTest.png(fileSize, 1);
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		write(body, "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n"
				+ "Content-Type: image/png\r\n\r\n");
		body.write(file);
		write(body, "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"credit\"\r\n\r\n직접 촬영");
		write(body, "\r\n--" + BOUNDARY
				+ "\r\nContent-Disposition: form-data; name=\"rightsConfirmed\"\r\n\r\ntrue");
		write(body, "\r\n--" + BOUNDARY + "--\r\n");
		return BodyPublishers.ofByteArray(body.toByteArray());
	}

	private static void write(ByteArrayOutputStream out, String text) throws IOException {
		out.write(text.getBytes(StandardCharsets.UTF_8));
	}

	private HttpResponse<String> upload(int menuId, int fileSize) throws Exception {
		return send(request("/api/admin/menus/" + menuId + "/photo")
				.header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
				.header("X-XSRF-TOKEN", csrf())
				.PUT(form(fileSize)));
	}

	@Test
	void 컨테이너_제한을_넘어도_연결을_끊지_않고_400() throws Exception {
		int id = jdbc.queryForObject(
				"insert into menus(slug, name, status) values ('dujjonku', '두쫀쿠', 'CANDIDATE') returning id",
				Integer.class);
		// 파일 제한(2MB)을 1바이트 넘는 경우, 요청 제한(3MB)과 Tomcat 기본 swallow(2MB)를 크게 넘는 경우.
		for (int size : new int[] {MenuPhotoApiTest.MAX + 1, 8 * 1024 * 1024}) {
			HttpResponse<String> response = upload(id, size);
			assertThat(response.statusCode()).isEqualTo(400);
			assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("INVALID_PHOTO");
			assertThat((String) JsonPath.read(response.body(), "$.message")).isEqualTo("사진은 2MB 이하여야 합니다");
		}
		HttpResponse<String> ok = upload(id, MenuPhotoApiTest.MAX);
		assertThat(ok.statusCode()).isEqualTo(200);
		assertThat((String) JsonPath.read(ok.body(), "$.credit")).isEqualTo("직접 촬영");
	}
}
