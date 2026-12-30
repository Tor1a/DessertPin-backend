package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dessertpin.trend.NaverTrendProperties;
import com.dessertpin.trend.TrendSourceException;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NaverBlogSearchSourceTest {

	static final MediaType NAVER_TYPE = MediaType.parseMediaType("text/plain;charset=UTF-8");
	static final String CLIENT_ID = "test-id-value";
	static final String CLIENT_SECRET = "test-secret-value";
	static final String URL = "http://naver.test/search/v1/blog?query=%EB%94%94%EC%A0%80%ED%8A%B8&display=100&start=101&sort=date";
	static final String ANY = "http://naver.test/search/v1/blog?query=t&display=100&start=1&sort=date";

	MockRestServiceServer server;
	NaverBlogSearchSource source;

	@BeforeEach
	void 준비한다() {
		source = sourceWith(CLIENT_ID, CLIENT_SECRET);
	}

	private NaverBlogSearchSource sourceWith(String id, String secret) {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		return new NaverBlogSearchSource(builder, new NaverTrendProperties("http://naver.test", id, secret));
	}

	@Test
	void 요청에_질의와_쪽과_키_헤더를_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header("X-NCP-APIGW-API-KEY-ID", CLIENT_ID))
			.andExpect(header("X-NCP-APIGW-API-KEY", CLIENT_SECRET))
			.andRespond(withSuccess("{\"items\":[]}", NAVER_TYPE));

		source.fetch("디저트", 2);

		server.verify();
	}

	@Test
	void 응답의_글을_돌려준다() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("""
			{"items":[{"title":"<b>머랭롤</b> 후기","link":"https://blog.naver.com/a/1","postdate":"20261221"}]}
			""", NAVER_TYPE));

		assertThat(source.fetch("t", 1)).containsExactly(
			new BlogPost("https://blog.naver.com/a/1", "<b>머랭롤</b> 후기", LocalDate.of(2026, 12, 21), ""));
	}

	@Test
	void 날짜나_링크가_잘못된_항목은_건너뛴다() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("""
			{"items":[
			 {"title":"a","link":"https://x/1","postdate":""},
			 {"title":"b","link":"https://x/2"},
			 {"title":"c","link":"https://x/3","postdate":"2026-12-21"},
			 {"title":"d","link":"https://x/4","postdate":"20261340"},
			 {"title":"e","link":"","postdate":"20261221"},
			 {"title":"f","postdate":"20261221"},
			 {"title":"ok","link":"https://x/5","postdate":"20261220"}]}
			""", NAVER_TYPE));

		assertThat(source.fetch("t", 1)).containsExactly(
			new BlogPost("https://x/5", "ok", LocalDate.of(2026, 12, 20), ""));
	}

	@Test
	void items가_없으면_FAILED() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("{\"total\":0}", NAVER_TYPE));

		assertReason(Reason.FAILED);
	}

	@Test
	void items가_빈_배열이면_빈_목록() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("{\"items\":[]}", NAVER_TYPE));

		assertThat(source.fetch("t", 1)).isEmpty();
	}

	@Test
	void status_429면_RATE_LIMITED() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertReason(Reason.RATE_LIMITED);
	}

	@Test
	void 요약을_함께_읽는다() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("""
			{"items":[{"title":"a","link":"https://x/1","postdate":"20261221","description":"<b>부천</b> 머랭롤 맛집"}]}
			""", NAVER_TYPE));

		List<BlogPost> posts = source.fetch("t", 1);

		assertThat(posts.get(0).description()).isEqualTo("<b>부천</b> 머랭롤 맛집");
	}

	@Test
	void 요약이_없으면_빈_문자열() {
		server.expect(requestTo(ANY)).andRespond(withSuccess("""
			{"items":[{"title":"a","link":"https://x/1","postdate":"20261221"}]}
			""", NAVER_TYPE));

		assertThat(source.fetch("t", 1).get(0).description()).isEmpty();
	}

	@Test
	void 일별_한도_초과는_DAILY_QUOTA() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
			.body("{\"errorMessage\":\"일별 사용량 한도가 초과하였습니다\"}").contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> source.fetch("t", 1)).isInstanceOfSatisfying(TrendSourceException.class, e -> {
			assertThat(e.reason()).isEqualTo(Reason.DAILY_QUOTA);
			assertThat(e.getMessage()).contains("status=429").doesNotContain("errorMessage").doesNotContain("한도");
			assertThat(e.getCause()).isNull();
		});
	}

	@Test
	void 다른_429는_RATE_LIMITED() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
			.body("{\"errorMessage\":\"too many\"}").contentType(MediaType.APPLICATION_JSON));

		assertReason(Reason.RATE_LIMITED);
	}

	@Test
	void status_401이면_AUTH_FAILED() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

		assertReason(Reason.AUTH_FAILED);
	}

	@Test
	void status_500이면_FAILED() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

		assertReason(Reason.FAILED);
	}

	@Test
	void 오류_메시지에_키_값이_없다() {
		server.expect(requestTo(ANY)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
			.body("{\"error\":\"" + CLIENT_ID + " " + CLIENT_SECRET + "\"}").contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> source.fetch("t", 1))
			.isInstanceOf(TrendSourceException.class)
			.satisfies(e -> {
				assertThat(e.getMessage()).contains("status=401").doesNotContain(CLIENT_ID).doesNotContain(CLIENT_SECRET);
				assertThat(e.getCause() == null ? "" : String.valueOf(e.getCause().getMessage()))
					.doesNotContain(CLIENT_ID).doesNotContain(CLIENT_SECRET);
			});
	}

	@Test
	void 키가_비면_available이_false이고_fetch는_UNAVAILABLE() {
		for (String[] keys : new String[][] {{"", ""}, {CLIENT_ID, ""}, {"", CLIENT_SECRET}, {null, null}}) {
			NaverBlogSearchSource empty = sourceWith(keys[0], keys[1]);

			assertThat(empty.available()).isFalse();
			assertThatThrownBy(() -> empty.fetch("t", 1)).isInstanceOfSatisfying(TrendSourceException.class,
				e -> assertThat(e.reason()).isEqualTo(Reason.UNAVAILABLE));
			server.verify();
		}
	}

	@Test
	void 키가_있으면_available이_true() {
		assertThat(source.available()).isTrue();
	}

	private void assertReason(Reason reason) {
		assertThatThrownBy(() -> source.fetch("t", 1)).isInstanceOfSatisfying(TrendSourceException.class,
			e -> assertThat(e.reason()).isEqualTo(reason));
	}
}
