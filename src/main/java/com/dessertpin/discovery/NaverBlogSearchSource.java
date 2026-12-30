package com.dessertpin.discovery;

import com.dessertpin.trend.NaverTrendProperties;
import com.dessertpin.trend.TrendSourceException;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class NaverBlogSearchSource implements BlogTitleSource {

	static final int PAGE_SIZE = 100;
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
	private static final DateTimeFormatter POST_DATE = DateTimeFormatter.BASIC_ISO_DATE;
	private static final String DAILY_QUOTA_MARKER = "일별 사용량 한도";

	private static final JsonMapper JSON = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final RestClient client;
	private final String clientId;
	private final String clientSecret;

	@Autowired
	public NaverBlogSearchSource(NaverTrendProperties props) {
		this(RestClient.builder().requestFactory(timeoutFactory()), props);
	}

	// 테스트에서 요청 팩토리가 이미 지정된 빌더(MockRestServiceServer)를 넘길 수 있다.
	NaverBlogSearchSource(RestClient.Builder builder, NaverTrendProperties props) {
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
	public boolean available() {
		return hasText(clientId) && hasText(clientSecret);
	}

	@Override
	public List<BlogPost> fetch(String query, int page) {
		if (!available()) {
			throw new TrendSourceException(Reason.UNAVAILABLE, "네이버 API 키가 설정되지 않았습니다");
		}
		int start = (page - 1) * PAGE_SIZE + 1;
		try {
			// 실제 서비스는 JSON을 text/plain으로 내려 주므로 문자열로 받아 직접 해석한다.
			String raw = client.get()
				.uri("/search/v1/blog?query={query}&display={display}&start={start}&sort=date",
					query, PAGE_SIZE, start)
				.header("X-NCP-APIGW-API-KEY-ID", clientId)
				.header("X-NCP-APIGW-API-KEY", clientSecret)
				.retrieve()
				.body(String.class);
			return toPosts(raw == null || raw.isBlank() ? null : JSON.readValue(raw, Response.class));
		} catch (RestClientResponseException e) {
			// 응답 본문·요청 헤더는 메시지에 넣지 않는다(키 노출 방지). 상태 코드만 적고, 본문은 한도 구분에만 쓴다.
			int status = e.getStatusCode().value();
			Reason reason = switch (status) {
				case 429 -> e.getResponseBodyAsString(StandardCharsets.UTF_8).contains(DAILY_QUOTA_MARKER)
					? Reason.DAILY_QUOTA : Reason.RATE_LIMITED;
				case 401, 403 -> Reason.AUTH_FAILED;
				default -> Reason.FAILED;
			};
			throw new TrendSourceException(reason, "네이버 블로그 검색 실패: status=" + status);
		} catch (Exception e) {
			throw new TrendSourceException(Reason.FAILED,
				"네이버 블로그 검색 실패: " + e.getClass().getSimpleName());
		}
	}

	private static List<BlogPost> toPosts(Response response) {
		if (response == null || response.items() == null) {
			throw new IllegalStateException("응답에 items가 없습니다");
		}
		List<BlogPost> posts = new ArrayList<>();
		for (Item item : response.items()) {
			if (item == null || !hasText(item.link()) || !hasText(item.postdate())) {
				continue;
			}
			LocalDate date;
			try {
				date = LocalDate.parse(item.postdate().strip(), POST_DATE);
			} catch (RuntimeException e) {
				continue;
			}
			posts.add(new BlogPost(item.link().strip(), item.title() == null ? "" : item.title(), date,
				item.description() == null ? "" : item.description()));
		}
		return List.copyOf(posts);
	}

	private static boolean hasText(String s) {
		return s != null && !s.isBlank();
	}

	record Response(List<Item> items) {
	}

	record Item(String title, String link, String postdate, String description) {
	}
}
