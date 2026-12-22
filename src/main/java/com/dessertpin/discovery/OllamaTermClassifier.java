package com.dessertpin.discovery;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OllamaTermClassifier implements TermClassifier {

	static final int CHUNK_SIZE = 20;
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(180);

	static final String SYSTEM_PROMPT = "너는 한국 디저트 유행을 조사하는 분류기다. 블로그 글 제목에서 뽑은 단어 목록을 받는다. "
		+ "각 단어가 '가게에서 사 먹는 디저트 메뉴의 이름'이면 true, 아니면 false로 답한다. "
		+ "true 예: 소금빵, 약과, 탕후루, 크룽지, 두쫀쿠(두바이 쫀득 쿠키의 줄임말). "
		+ "false 예: 지역·동네·도시 이름(성수, 연남동, 전포, 파주, 춘천, 김포, 부산), 가게·브랜드 이름(스타벅스, 성심당), "
		+ "꾸밈말(맛있는, 가득한), 재료·맛 이름만 있는 것(딸기, 피스타치오), 일반 낱말(후기, 웨이팅, 팝업). "
		+ "먹을 수 있는 디저트가 아니면 반드시 false다. 뜻을 모르는 단어도 false다. "
		+ "모든 단어에 대해 빠짐없이 답한다.";

	private static final Map<String, Object> FORMAT = Map.of(
		"type", "object",
		"properties", Map.of("items", Map.of(
			"type", "array",
			"items", Map.of(
				"type", "object",
				"properties", Map.of(
					"term", Map.of("type", "string"),
					"menu", Map.of("type", "boolean")),
				"required", List.of("term", "menu")))),
		"required", List.of("items"));

	private static final JsonMapper JSON = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final RestClient client;
	private final String baseUrl;
	private final String model;

	@Autowired
	public OllamaTermClassifier(DiscoveryProperties props) {
		this(RestClient.builder().requestFactory(timeoutFactory()), props);
	}

	// 테스트에서 요청 팩토리가 이미 지정된 빌더(MockRestServiceServer)를 넘길 수 있다.
	OllamaTermClassifier(RestClient.Builder builder, DiscoveryProperties props) {
		this.baseUrl = props.ollama() == null ? null : props.ollama().baseUrl();
		this.model = props.ollama() == null ? null : props.ollama().model();
		this.client = hasText(baseUrl) ? builder.baseUrl(baseUrl.strip()).build() : builder.build();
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
		return hasText(baseUrl) && hasText(model);
	}

	@Override
	public String name() {
		return "ollama:" + model;
	}

	@Override
	public Map<String, Boolean> classify(List<String> terms) {
		if (!available()) {
			throw new ClassifierException("Ollama 설정이 없습니다", ClassifierException.Kind.TRANSPORT);
		}
		Map<String, Boolean> result = new LinkedHashMap<>();
		for (int from = 0; from < terms.size(); from += CHUNK_SIZE) {
			List<String> chunk = terms.subList(from, Math.min(from + CHUNK_SIZE, terms.size()));
			classifyChunk(chunk, result);
		}
		return result;
	}

	private void classifyChunk(List<String> chunk, Map<String, Boolean> result) {
		String raw;
		StringBuilder text = new StringBuilder("단어 목록:");
		for (String term : chunk) {
			text.append("\n- ").append(term);
		}
		Map<String, Object> body = Map.of(
			"model", model,
			"stream", false,
			"options", Map.of("temperature", 0, "num_ctx", 8192),
			"format", FORMAT,
			"messages", List.of(
				Map.of("role", "system", "content", SYSTEM_PROMPT),
				Map.of("role", "user", "content", text.toString())));
		try {
			raw = client.post()
				.uri("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(String.class);
		}
		catch (RestClientResponseException e) {
			throw new ClassifierException("Ollama 분류 실패: status=" + e.getStatusCode().value(),
				ClassifierException.Kind.TRANSPORT);
		}
		catch (Exception e) { // 연결 실패, 시간 초과, I/O 오류
			throw new ClassifierException("Ollama 분류 실패: " + e.getClass().getSimpleName(),
				ClassifierException.Kind.TRANSPORT);
		}
		try {
			Chat chat = raw == null || raw.isBlank() ? null : JSON.readValue(raw, Chat.class);
			if (chat == null || chat.message() == null || !hasText(chat.message().content())) {
				throw new IllegalStateException("응답에 message.content가 없습니다");
			}
			Answer answer = JSON.readValue(chat.message().content(), Answer.class);
			if (answer == null || answer.items() == null) {
				throw new IllegalStateException("응답에 items가 없습니다");
			}
			Set<String> sent = new LinkedHashSet<>(chunk);
			for (AnswerItem item : answer.items()) {
				if (item == null || item.term() == null || item.menu() == null) {
					continue;
				}
				String term = item.term().strip();
				// 보낸 단어와 정확히 같은 것만 받고, 같은 단어가 또 오면 첫 값을 쓴다.
				if (sent.contains(term)) {
					result.putIfAbsent(term, item.menu());
				}
			}
		}
		catch (Exception e) {
			throw new ClassifierException("Ollama 응답 해석 실패: " + e.getClass().getSimpleName(),
				ClassifierException.Kind.BAD_CONTENT);
		}
	}

	private static boolean hasText(String s) {
		return s != null && !s.isBlank();
	}

	record Chat(Message message) {
	}

	record Message(String content) {
	}

	record Answer(List<AnswerItem> items) {
	}

	record AnswerItem(String term, Boolean menu) {
	}
}
