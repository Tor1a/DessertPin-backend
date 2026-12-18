package com.dessertpin.revalidate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NextPageRevalidatorTest {

	static final String URL = "http://next.test/internal/revalidate";

	MockRestServiceServer server;
	NextPageRevalidator revalidator;

	@BeforeEach
	void 준비한다() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		revalidator = new NextPageRevalidator(builder, new RevalidateProperties("http://next.test", "s3cret"));
	}

	@Test
	void 비밀키_헤더와_경로_본문을_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("x-revalidate-secret", "s3cret"))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(content().json("{\"paths\":[\"/\",\"/menus/dujjonku\"]}"))
			.andRespond(withSuccess());

		revalidator.revalidate(List.of("/", "/menus/dujjonku"));

		server.verify();
	}

	@Test
	void 두_번_실패하고_세_번째에_성공하면_끝난다() {
		server.expect(times(2), requestTo(URL)).andRespond(withServerError());
		server.expect(requestTo(URL)).andRespond(withSuccess());

		revalidator.revalidate(List.of("/"));

		server.verify();
	}

	@Test
	void 세_번_모두_실패하면_예외_없이_로그만_남긴다() {
		server.expect(times(3), requestTo(URL)).andRespond(withServerError());

		assertThatCode(() -> revalidator.revalidate(List.of("/"))).doesNotThrowAnyException();

		server.verify();
	}
}
