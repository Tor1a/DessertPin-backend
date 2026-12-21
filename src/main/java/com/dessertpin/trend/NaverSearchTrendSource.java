package com.dessertpin.trend;

import com.dessertpin.trend.TrendSourceException.Reason;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class NaverSearchTrendSource implements SearchTrendSource {

	static final String KEY = "naver-datalab";
	static final int MAX_KEYWORDS = 5;
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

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
		List<String> sent = keywords.size() > MAX_KEYWORDS ? keywords.subList(0, MAX_KEYWORDS) : keywords;
		Map<String, Object> body = Map.of(
			"startDate", start.toString(),
			"endDate", end.toString(),
			"timeUnit", "date",
			"keywordGroups", List.of(Map.of("groupName", sent.get(0), "keywords", sent)));

		Response response;
		try {
			response = client.post()
				.uri("/search-trend/v1/search")
				.header("X-NCP-APIGW-API-KEY-ID", clientId)
				.header("X-NCP-APIGW-API-KEY", clientSecret)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(Response.class);
		} catch (RestClientResponseException e) {
			// 응답 본문·요청 헤더는 메시지에 넣지 않는다(키 노출 방지). 상태 코드만 적는다.
			int status = e.getStatusCode().value();
			Reason reason = status == HttpStatus.TOO_MANY_REQUESTS.value() ? Reason.RATE_LIMITED : Reason.FAILED;
			throw new TrendSourceException(reason, "네이버 검색 추이 조회 실패: status=" + status);
		} catch (Exception e) {
			throw new TrendSourceException(Reason.FAILED,
				"네이버 검색 추이 조회 실패: " + e.getClass().getSimpleName());
		}
		return toRatios(response);
	}

	private static List<DailyRatio> toRatios(Response response) {
		if (response == null || response.results() == null || response.results().isEmpty()) {
			return List.of();
		}
		List<Datum> data = response.results().get(0).data();
		if (data == null) {
			return List.of();
		}
		return data.stream()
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
