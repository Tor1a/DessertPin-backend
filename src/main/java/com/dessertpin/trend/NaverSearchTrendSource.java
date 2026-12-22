package com.dessertpin.trend;

import com.dessertpin.trend.TrendSourceException.Reason;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class NaverSearchTrendSource implements SearchTrendSource {

	static final String KEY = "naver-datalab";
	static final int MAX_KEYWORDS = 5;
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

	private static final JsonMapper JSON = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final RestClient client;
	private final String clientId;
	private final String clientSecret;

	@Autowired
	public NaverSearchTrendSource(NaverTrendProperties props) {
		this(RestClient.builder().requestFactory(timeoutFactory()), props);
	}

	// 테스트에서 요청 팩토리가 이미 지정된 빌더(MockRestServiceServer)를 넘길 수 있다.
	NaverSearchTrendSource(RestClient.Builder builder, NaverTrendProperties props) {
		this.client = builder.baseUrl(props.baseUrl()).build();
		this.clientId = props.clientId();
		this.clientSecret = props.clientSecret();
	}

	private static JdkClientHttpRequestFactory timeoutFactory() {
		HttpClient httpClient = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(CONNECT_TIMEOUT)
			.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(READ_TIMEOUT);
		return factory;
	}

	@Override
	public String key() {
		return KEY;
	}

	@Override
	public boolean available() {
		return hasText(clientId) && hasText(clientSecret);
	}

	@Override
	public List<DailyRatio> fetch(List<String> keywords, LocalDate start, LocalDate end) {
		if (!available()) {
			throw new TrendSourceException(Reason.UNAVAILABLE, "네이버 API 키가 설정되지 않았습니다");
		}
		List<String> sent = keywords.stream()
			.filter(NaverSearchTrendSource::hasText)
			.limit(MAX_KEYWORDS)
			.toList();
		if (sent.isEmpty()) {
			throw new IllegalArgumentException("검색어가 비어 있습니다");
		}
		Map<String, Object> body = Map.of(
			"startDate", start.toString(),
			"endDate", end.toString(),
			"timeUnit", "date",
			"keywordGroups", List.of(Map.of("groupName", sent.get(0), "keywords", sent)));

		try {
			// 실제 서비스는 JSON을 text/plain으로 내려 주므로 문자열로 받아 직접 해석한다.
			String raw = client.post()
				.uri("/search-trend/v1/search")
				.header("X-NCP-APIGW-API-KEY-ID", clientId)
				.header("X-NCP-APIGW-API-KEY", clientSecret)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(String.class);
			return toRatios(raw == null || raw.isBlank() ? null : JSON.readValue(raw, Response.class));
		} catch (RestClientResponseException e) {
			// 응답 본문·요청 헤더는 메시지에 넣지 않는다(키 노출 방지). 상태 코드만 적는다.
			int status = e.getStatusCode().value();
			Reason reason = switch (status) {
				case 429 -> Reason.RATE_LIMITED;
				case 401, 403 -> Reason.AUTH_FAILED;
				default -> Reason.FAILED;
			};
			throw new TrendSourceException(reason, "네이버 검색 추이 조회 실패: status=" + status);
		} catch (Exception e) {
			// 연결 실패와 응답 해석 실패(잘못된 날짜, 빠진 필드 등)를 모두 FAILED로 돌려준다.
			throw new TrendSourceException(Reason.FAILED,
				"네이버 검색 추이 조회 실패: " + e.getClass().getSimpleName());
		}
	}

	private static List<DailyRatio> toRatios(Response response) {
		// 본문이 없거나 results 필드가 없으면 장애로 본다. 명시적인 빈 배열만 "검색 없음"이다.
		if (response == null || response.results() == null) {
			throw new IllegalStateException("응답에 results가 없습니다");
		}
		if (response.results().isEmpty() || response.results().get(0).data() == null) {
			return List.of();
		}
		return response.results().get(0).data().stream()
			.map(d -> new DailyRatio(LocalDate.parse(d.period()), d.ratio()))
			.sorted(Comparator.comparing(DailyRatio::date))
			.toList();
	}

	private static boolean hasText(String s) {
		return s != null && !s.isBlank();
	}

	record Response(List<Result> results) {
	}

	record Result(List<Datum> data) {
	}

	record Datum(String period, double ratio) {
	}
}
