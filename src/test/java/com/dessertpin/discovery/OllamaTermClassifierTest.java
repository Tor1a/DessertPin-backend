package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OllamaTermClassifierTest {

	static final String URL = "http://ollama.test/api/chat";
	static final String PROMPT = "너는 한국 디저트 유행을 조사하는 분류기다. 블로그 글 제목에서 뽑은 단어 목록을 받는다. "
		+ "각 단어가 '가게에서 사 먹는 디저트 메뉴의 이름'이면 true, 아니면 false로 답한다. "
		+ "true 예: 소금빵, 약과, 탕후루, 크룽지, 두쫀쿠(두바이 쫀득 쿠키의 줄임말). "
		+ "false 예: 지역·동네·도시 이름(성수, 연남동, 전포, 파주, 춘천, 김포, 부산), 가게·브랜드 이름(스타벅스, 성심당), "
		+ "꾸밈말(맛있는, 가득한), 재료·맛 이름만 있는 것(딸기, 피스타치오), 일반 낱말(후기, 웨이팅, 팝업). "
		+ "먹을 수 있는 디저트가 아니면 반드시 false다. 뜻을 모르는 단어도 false다. "
		+ "모든 단어에 대해 빠짐없이 답한다.";
	static final JsonMapper JSON = JsonMapper.builder().build();

	MockRestServiceServer server;
	OllamaTermClassifier classifier;

	@BeforeEach
	void 준비한다() {
		classifier = classifierWith("http://ollama.test");
	}

	private OllamaTermClassifier classifierWith(String baseUrl) {
		return classifierWith(baseUrl, "gemma3:12b");
	}

	private OllamaTermClassifier classifierWith(String baseUrl, String model) {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		return new OllamaTermClassifier(builder,
			new DiscoveryProperties(false, 8, 200, 5, List.of("디저트"), new DiscoveryProperties.Ollama(baseUrl, model)));
	}

	private static String reply(String itemsJson) {
		String content = "{\"items\":" + itemsJson + "}";
		return JSON.writeValueAsString(Map.of("message", Map.of("role", "assistant", "content", content), "done", true));
	}

	@Test
	void 요청_본문을_스펙대로_만든다() {
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(request -> {
				JsonNode body = JSON.readTree(((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString());
				assertThat(body.get("model").asText()).isEqualTo("gemma3:12b");
				assertThat(body.get("stream").asBoolean()).isFalse();
				assertThat(body.get("options").get("temperature").asInt()).isZero();
				assertThat(body.get("options").get("num_ctx").asInt()).isEqualTo(8192);
				assertThat(body.get("format").get("type").asText()).isEqualTo("object");
				JsonNode item = body.get("format").get("properties").get("items").get("items");
				assertThat(item.get("properties").get("term").get("type").asText()).isEqualTo("string");
				assertThat(item.get("properties").get("menu").get("type").asText()).isEqualTo("boolean");
				assertThat(item.get("required")).hasSize(2);
				assertThat(body.get("format").get("required").get(0).asText()).isEqualTo("items");
				assertThat(body.get("messages").get(0).get("role").asText()).isEqualTo("system");
				assertThat(body.get("messages").get(0).get("content").asText()).isEqualTo(PROMPT);
				assertThat(body.get("messages").get(1).get("role").asText()).isEqualTo("user");
				assertThat(body.get("messages").get(1).get("content").asText()).isEqualTo("단어 목록:\n- 머랭롤\n- 성수");
			})
			.andRespond(withSuccess(reply("[]"), MediaType.APPLICATION_JSON));

		classifier.classify(List.of("머랭롤", "성수"));

		server.verify();
	}

	@Test
	void 응답을_단어별_참거짓으로_돌려준다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			reply("[{\"term\":\"머랭롤\",\"menu\":true},{\"term\":\"성수\",\"menu\":false}]"), MediaType.APPLICATION_JSON));

		assertThat(classifier.classify(List.of("머랭롤", "성수"))).containsExactlyInAnyOrderEntriesOf(
			Map.of("머랭롤", true, "성수", false));
	}

	@Test
	void 보내지_않은_단어는_버리고_빠진_단어는_맵에_없고_중복은_첫_값() {
		server.expect(requestTo(URL)).andRespond(withSuccess(reply("""
			[{"term":"머랭롤","menu":true},{"term":"탕후루","menu":true},{"term":" 머랭롤 ","menu":false}]
			"""), MediaType.APPLICATION_JSON));

		Map<String, Boolean> result = classifier.classify(List.of("머랭롤", "성수"));

		assertThat(result).containsExactlyEntriesOf(Map.of("머랭롤", true));
	}

	@Test
	void 응답_단어의_앞뒤_공백은_벗겨서_맞춘다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			reply("[{\"term\":\" 머랭롤\",\"menu\":true}]"), MediaType.APPLICATION_JSON));

		assertThat(classifier.classify(List.of("머랭롤"))).containsExactlyEntriesOf(Map.of("머랭롤", true));
	}

	@Test
	void 단어_45개는_20_20_5개로_나눠_세_번_요청한다() {
		List<Integer> sizes = new ArrayList<>();
		AtomicInteger n = new AtomicInteger();
		server.expect(times(3), requestTo(URL)).andExpect(request -> {
			JsonNode body = JSON.readTree(((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString());
			String text = body.get("messages").get(1).get("content").asText();
			sizes.add(text.split("\n").length - 1);
		}).andRespond(request -> {
			n.incrementAndGet();
			return withSuccess(reply("[]"), MediaType.APPLICATION_JSON).createResponse(request);
		});
		List<String> terms = new ArrayList<>();
		for (int i = 0; i < 45; i++) {
			terms.add("단어" + i);
		}

		classifier.classify(terms);

		server.verify();
		assertThat(sizes).containsExactly(20, 20, 5);
	}

	@Test
	void 한_묶음이_실패하면_예외를_던진다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(reply("[]"), MediaType.APPLICATION_JSON));
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
		List<String> terms = new ArrayList<>();
		for (int i = 0; i < 25; i++) {
			terms.add("단어" + i);
		}

		assertThatThrownBy(() -> classifier.classify(terms)).isInstanceOf(ClassifierException.class);
	}

	@Test
	void content가_JSON이_아니면_ClassifierException() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			JSON.writeValueAsString(Map.of("message", Map.of("content", "죄송합니다"))), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> classifier.classify(List.of("머랭롤"))).isInstanceOf(ClassifierException.class)
			.extracting(e -> ((ClassifierException) e).kind()).isEqualTo(ClassifierException.Kind.BAD_CONTENT);
	}

	@Test
	void items가_없는_응답이면_ClassifierException() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			JSON.writeValueAsString(Map.of("message", Map.of("content", "{}"))), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> classifier.classify(List.of("머랭롤"))).isInstanceOf(ClassifierException.class)
			.extracting(e -> ((ClassifierException) e).kind()).isEqualTo(ClassifierException.Kind.BAD_CONTENT);
	}

	@Test
	void status_500이면_ClassifierException() {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

		assertThatThrownBy(() -> classifier.classify(List.of("머랭롤"))).isInstanceOf(ClassifierException.class)
			.extracting(e -> ((ClassifierException) e).kind()).isEqualTo(ClassifierException.Kind.TRANSPORT);
	}

	@Test
	void base_url이_비면_available이_false이고_classify는_ClassifierException() {
		for (String url : new String[] {"", " ", null}) {
			OllamaTermClassifier empty = classifierWith(url);

			assertThat(empty.available()).isFalse();
			assertThatThrownBy(() -> empty.classify(List.of("머랭롤"))).isInstanceOf(ClassifierException.class);
			server.verify();
		}
	}

	@Test
	void 모델이_비면_available이_false() {
		for (String model : new String[] {"", " ", null}) {
			assertThat(classifierWith("http://ollama.test", model).available()).isFalse();
		}
	}

	@Test
	void 빈_목록이면_요청_없이_빈_맵() {
		assertThat(classifier.classify(List.of())).isEmpty();
		server.verify();
	}

	@Test
	void name은_ollama와_모델() {
		assertThat(classifier.available()).isTrue();
		assertThat(classifier.name()).isEqualTo("ollama:gemma3:12b");
	}
}
