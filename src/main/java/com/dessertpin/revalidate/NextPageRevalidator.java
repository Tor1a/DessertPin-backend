package com.dessertpin.revalidate;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
public class NextPageRevalidator implements PageRevalidator {

	static final int MAX_ATTEMPTS = 3;
	static final int MAX_PATHS_PER_REQUEST = 50;
	private static final Duration TIMEOUT = Duration.ofSeconds(2);

	private final RestClient client;
	private final String secret;

	@Autowired
	public NextPageRevalidator(RevalidateProperties props) {
		this(RestClient.builder().requestFactory(timeoutFactory()), props);
	}

	// 테스트에서 요청 팩토리가 이미 지정된 빌더(MockRestServiceServer)를 넘길 수 있다.
	NextPageRevalidator(RestClient.Builder builder, RevalidateProperties props) {
		this.client = builder.baseUrl(props.nextOrigin()).build();
		this.secret = props.secret();
	}

	private static JdkClientHttpRequestFactory timeoutFactory() {
		// 기본값(HTTP/2)은 h2c 업그레이드 헤더를 보내는데 Next.js(Node)가 받지 못하고 연결을 끊는다.
		HttpClient httpClient = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(TIMEOUT)
			.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(TIMEOUT);
		return factory;
	}

	/** 중복을 빼고 50개씩 나눠 보낸다. 묶음마다 따로 재시도하므로 한 묶음이 실패해도 다음 묶음은 보낸다. */
	@Override
	public void revalidate(List<String> paths) {
		List<String> unique = List.copyOf(new LinkedHashSet<>(paths));
		for (int from = 0; from < unique.size(); from += MAX_PATHS_PER_REQUEST) {
			send(unique.subList(from, Math.min(from + MAX_PATHS_PER_REQUEST, unique.size())));
		}
	}

	private void send(List<String> paths) {
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			try {
				client.post()
					.uri("/internal/revalidate")
					.header("x-revalidate-secret", secret)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("paths", paths))
					.retrieve()
					.toBodilessEntity();
				return;
			} catch (Exception e) {
				if (attempt == MAX_ATTEMPTS) {
					// 비밀키가 로그에 남지 않도록 경로와 시도 횟수, 예외 종류만 적는다.
					log.error("페이지 재생성 호출 실패: paths={}, attempts={}, cause={}",
							paths, attempt, e.getClass().getSimpleName());
				}
			}
		}
	}
}
