package com.dessertpin.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NaverSearchTrendSourceTest {

	// 실제 서비스는 JSON 본문을 text/plain으로 내려 준다.
	static final MediaType NAVER_TYPE = MediaType.parseMediaType("text/plain;charset=UTF-8");
	static final String URL = "http://naver.test/search-trend/v1/search";
	static final String CLIENT_ID = "test-id-value";
	static final String CLIENT_SECRET = "test-secret-value";
	static final LocalDate START = LocalDate.of(2026, 10, 26);
	static final LocalDate END = LocalDate.of(2026, 12, 20);

	MockRestServiceServer server;
	NaverSearchTrendSource source;

	@BeforeEach
	void 준비한다() {
		source = sourceWith(CLIENT_ID, CLIENT_SECRET);
	}

	private NaverSearchTrendSource sourceWith(String id, String secret) {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		return new NaverSearchTrendSource(builder, new NaverTrendProperties("http://naver.test", id, secret));
	}

	@Test
	void 요청에_키_헤더와_본문을_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("X-NCP-APIGW-API-KEY-ID", CLIENT_ID))
			.andExpect(header("X-NCP-APIGW-API-KEY", CLIENT_SECRET))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(content().json("""
				{"startDate":"2026-10-26","endDate":"2026-12-20","timeUnit":"date",
				 "keywordGroups":[{"groupName":"두쫀쿠","keywords":["두쫀쿠","두바이쫀득쿠키"]}]}
				""", true))
			.andRespond(withSuccess("{\"results\":[]}", NAVER_TYPE));

		source.fetch(List.of("두쫀쿠", "두바이쫀득쿠키"), START, END);

		server.verify();
	}

	@Test
	void 검색어는_앞_5개만_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(content().json("""
				{"keywordGroups":[{"groupName":"a","keywords":["a","b","c","d","e"]}]}
				"""))
			.andRespond(withSuccess("{\"results\":[]}", NAVER_TYPE));

		source.fetch(List.of("a", "b", "c", "d", "e", "f", "g"), START, END);

		server.verify();
	}

	@Test
	void 응답의_날짜별_값을_돌려준다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(RESPONSE, NAVER_TYPE));

		List<DailyRatio> result = source.fetch(List.of("두쫀쿠"), START, END);

		assertThat(result).containsExactly(
			new DailyRatio(LocalDate.of(2026, 10, 26), 15.51246),
			new DailyRatio(LocalDate.of(2026, 10, 27), 20.0),
			new DailyRatio(LocalDate.of(2026, 10, 29), 100.0));
	}

	@Test
	void 응답이_text_plain이어도_해석한다() {
		server.expect(requestTo(URL)).andRespond(withSuccess("""
			{"startDate":"2026-10-26","endDate":"2026-12-20","timeUnit":"date",
			 "results":[{"title":"두바이 쫀득 쿠키","keywords":["두쫀쿠","두바이쫀득쿠키"],"data":[
			  {"period":"2026-10-26","ratio":15.51246}]}]}
			""", NAVER_TYPE));

		assertThat(source.fetch(List.of("두쫀쿠"), START, END))
			.containsExactly(new DailyRatio(LocalDate.of(2026, 10, 26), 15.51246));
	}

	@Test
	void 응답이_application_json이어도_해석한다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(RESPONSE, MediaType.APPLICATION_JSON));

		assertThat(source.fetch(List.of("두쫀쿠"), START, END)).hasSize(3);
	}

	@Test
	void 응답이_뒤섞여_있어도_날짜_오름차순이다() {
		server.expect(requestTo(URL)).andRespond(withSuccess("""
			{"results":[{"title":"t","keywords":["t"],"data":[
			 {"period":"2026-10-29","ratio":3.0},{"period":"2026-10-26","ratio":1.0}]}]}
			""", NAVER_TYPE));

		List<DailyRatio> result = source.fetch(List.of("t"), START, END);

		assertThat(result).extracting(DailyRatio::date)
			.containsExactly(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 29));
	}

	@Test
	void results가_비면_빈_목록() {
		server.expect(requestTo(URL)).andRespond(withSuccess("{\"results\":[]}", NAVER_TYPE));

		assertThat(source.fetch(List.of("t"), START, END)).isEmpty();
	}

	@Test
	void data가_비면_빈_목록() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			"{\"results\":[{\"title\":\"t\",\"keywords\":[\"t\"],\"data\":[]}]}", NAVER_TYPE));

		assertThat(source.fetch(List.of("t"), START, END)).isEmpty();
	}

	@Test
	void status_429면_RATE_LIMITED() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertReason(TrendSourceException.Reason.RATE_LIMITED);
	}

	@Test
	void status_401이면_AUTH_FAILED() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

		assertReasonAndStatus(TrendSourceException.Reason.AUTH_FAILED, 401);
	}

	@Test
	void status_403이면_AUTH_FAILED() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

		assertReasonAndStatus(TrendSourceException.Reason.AUTH_FAILED, 403);
	}

	@Test
	void status_500이면_FAILED() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

		assertReasonAndStatus(TrendSourceException.Reason.FAILED, 500);
	}

	@Test
	void 연결_실패면_FAILED() {
		server.expect(requestTo(URL)).andRespond(request -> {
			throw new IOException("연결 거부");
		});

		assertReason(TrendSourceException.Reason.FAILED);
	}

	@Test
	void 키가_비면_available이_false이고_fetch는_UNAVAILABLE() {
		for (String[] keys : new String[][] {{"", ""}, {CLIENT_ID, ""}, {"", CLIENT_SECRET}, {null, null}, {" ", " "}}) {
			NaverSearchTrendSource empty = sourceWith(keys[0], keys[1]);

			assertThat(empty.available()).isFalse();
			assertThatThrownBy(() -> empty.fetch(List.of("t"), START, END))
				.isInstanceOfSatisfying(TrendSourceException.class,
					e -> assertThat(e.reason()).isEqualTo(TrendSourceException.Reason.UNAVAILABLE));
			server.verify();
		}
	}

	@Test
	void 키가_있으면_available이_true이고_key는_naver_datalab() {
		assertThat(source.available()).isTrue();
		assertThat(source.key()).isEqualTo("naver-datalab");
	}

	@Test
	void 오류_메시지에_키_값이_없다() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
			.body("{\"error\":\"" + CLIENT_ID + " " + CLIENT_SECRET + "\"}").contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> source.fetch(List.of("t"), START, END))
			.isInstanceOf(TrendSourceException.class)
			.satisfies(e -> {
				assertThat(e.getMessage()).doesNotContain(CLIENT_ID).doesNotContain(CLIENT_SECRET);
				assertThat(e.getCause() == null ? "" : String.valueOf(e.getCause().getMessage()))
					.doesNotContain(CLIENT_ID).doesNotContain(CLIENT_SECRET);
			});
	}

	@Test
	void 날짜_형식이_틀린_응답이면_FAILED() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			"{\"results\":[{\"data\":[{\"period\":\"2026-13-40\",\"ratio\":1.0}]}]}", NAVER_TYPE));

		assertReason(TrendSourceException.Reason.FAILED);
	}

	@Test
	void period가_없는_응답이면_FAILED() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			"{\"results\":[{\"data\":[{\"ratio\":1.0}]}]}", NAVER_TYPE));

		assertReason(TrendSourceException.Reason.FAILED);
	}

	@Test
	void results가_없는_응답이면_FAILED() {
		server.expect(requestTo(URL)).andRespond(withSuccess("{\"startDate\":\"2026-10-26\"}", NAVER_TYPE));

		assertReason(TrendSourceException.Reason.FAILED);
	}

	@Test
	void 본문이_빈_응답이면_FAILED() {
		server.expect(requestTo(URL)).andRespond(withSuccess());

		assertReason(TrendSourceException.Reason.FAILED);
	}

	@Test
	void 검색어가_비면_요청_없이_IllegalArgumentException() {
		assertThatThrownBy(() -> source.fetch(List.of(), START, END)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> source.fetch(java.util.Arrays.asList(null, " "), START, END))
			.isInstanceOf(IllegalArgumentException.class);
		server.verify();
	}

	@Test
	void 빈_검색어와_null은_버리고_앞_5개를_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(content().json("""
				{"keywordGroups":[{"groupName":"a","keywords":["a","b","c","d","e"]}]}
				""", false))
			.andRespond(withSuccess("{\"results\":[]}", NAVER_TYPE));

		source.fetch(java.util.Arrays.asList(null, " ", "a", "b", "", "c", "d", "e", "f"), START, END);

		server.verify();
	}

	private void assertReasonAndStatus(TrendSourceException.Reason reason, int status) {
		assertThatThrownBy(() -> source.fetch(List.of("t"), START, END)).isInstanceOfSatisfying(
			TrendSourceException.class, e -> {
				assertThat(e.reason()).isEqualTo(reason);
				assertThat(e.getMessage()).contains("status=" + status).doesNotContain(CLIENT_ID)
					.doesNotContain(CLIENT_SECRET);
			});
	}

	private void assertReason(TrendSourceException.Reason reason) {
		assertThatThrownBy(() -> source.fetch(List.of("t"), START, END))
			.isInstanceOfSatisfying(TrendSourceException.class, e -> assertThat(e.reason()).isEqualTo(reason));
	}

	static final String RESPONSE = """
		{"startDate":"2026-10-26","endDate":"2026-12-20","timeUnit":"date",
		 "results":[{"title":"두쫀쿠","keywords":["두쫀쿠"],"data":[
		  {"period":"2026-10-26","ratio":15.51246},
		  {"period":"2026-10-27","ratio":20.0},
		  {"period":"2026-10-29","ratio":100.0}]}]}
		""";
}
