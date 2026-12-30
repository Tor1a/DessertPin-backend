package com.dessertpin.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.MutableClock;
import com.dessertpin.support.StubBlogTitleSource;
import com.dessertpin.support.StubTermClassifier;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class DiscoveryServiceTest extends IntegrationTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

	@Autowired
	DiscoveryService service;

	@Autowired
	DiscoveryRunRepository runs;

	@Autowired
	DiscoveryProperties properties;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	StubBlogTitleSource source;

	@Autowired
	StubTermClassifier classifier;

	@Autowired
	MutableClock clock;

	@BeforeEach
	void 준비() {
		DbCleaner.clean(jdbc);
		source.reset();
		classifier.reset();
		clock.set(Instant.parse("2026-12-22T01:00:00Z"));
	}

	@AfterEach
	void 시계_되돌리기() {
		clock.reset();
	}

	private static List<BlogPost> 글(String word, int count, LocalDate date, String prefix) {
		List<BlogPost> posts = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			posts.add(new BlogPost("https://blog.example/" + prefix + i, word, date, ""));
		}
		return posts;
	}

	private Integer 건수(String term) {
		return jdbc.queryForObject("select coalesce(sum(d.post_count), 0) from discovery_term_daily d "
			+ "join discovery_terms t on t.id = d.term_id where t.term = ?", Integer.class, term);
	}

	private String 값(String column, String term) {
		return jdbc.queryForObject("select " + column + "::text from discovery_terms where term = ?", String.class,
			term);
	}

	private int 개수(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	@Test
	void 질의_설정이_application_yml에서_바인딩된다() {
		assertThat(properties.queries()).containsExactly("디저트", "신상 디저트", "디저트 카페", "요즘 유행 디저트");
	}

	@Test
	void 같은_글은_한_번만_센다() {
		List<BlogPost> same = List.of(new BlogPost("https://blog.example/a", "머랭롤", TODAY, ""));
		source.willReturn("디저트", 1, same);
		source.willReturn("신상 디저트", 1, same);

		DiscoveryRun first = service.runOnce();
		DiscoveryRun second = service.runOnce();

		assertThat(건수("머랭롤")).isEqualTo(1);
		assertThat(first.getNewPosts()).isEqualTo(1);
		assertThat(second.getNewPosts()).isZero();
		assertThat(first.getPostsFetched()).isEqualTo(2);
	}

	@Test
	void 한_제목에_같은_단어가_여러_번_나와도_한_번() {
		source.willReturn("디저트", 1, List.of(new BlogPost("https://blog.example/a", "머랭롤 머랭롤 머랭롤", TODAY, "")));

		service.runOnce();

		assertThat(건수("머랭롤")).isEqualTo(1);
	}

	@Test
	void 게시일별로_건수를_쌓는다() {
		List<BlogPost> posts = new ArrayList<>(글("머랭롤", 2, LocalDate.of(2026, 12, 20), "a"));
		posts.addAll(글("머랭롤", 1, LocalDate.of(2026, 12, 21), "b"));
		source.willReturn("디저트", 1, posts);

		service.runOnce();

		List<Integer> counts = jdbc.queryForList(
			"select post_count from discovery_term_daily order by post_date", Integer.class);
		assertThat(counts).containsExactly(2, 1);
	}

	@Test
	void 기준_이상인_단어만_분류기에_보낸다() {
		List<BlogPost> posts = new ArrayList<>(글("머랭롤", 8, TODAY, "a"));
		posts.addAll(글("성수", 7, TODAY, "b"));
		source.willReturn("디저트", 1, posts);

		service.runOnce();

		assertThat(classifier.received()).containsExactly("머랭롤");
	}

	@Test
	void 분류_결과를_저장하고_다시_묻지_않는다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.menu("머랭롤");

		DiscoveryRun first = service.runOnce();
		int afterFirst = classifier.received().size();
		DiscoveryRun second = service.runOnce();

		assertThat(first.getTermsClassified()).isEqualTo(1);
		assertThat(classifier.received()).hasSize(afterFirst);
		assertThat(second.getTermsClassified()).isZero();
		assertThat(second.getClassifyStatus()).isEqualTo("OK");
		assertThat(값("classification", "머랭롤")).isEqualTo("MENU");
		assertThat(값("classifier", "머랭롤")).isEqualTo("stub");
		assertThat(값("classified_at", "머랭롤")).isNotNull();
	}

	@Test
	void 답이_빠진_단어는_미분류로_남고_세_번까지만_보낸다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.omit("머랭롤");

		for (int i = 0; i < 4; i++) {
			service.runOnce();
		}

		assertThat(값("classification", "머랭롤")).isEqualTo("UNCLASSIFIED");
		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("3");
		assertThat(classifier.received()).containsExactly("머랭롤", "머랭롤", "머랭롤");
	}

	@Test
	void 답을_받은_단어는_시도_횟수가_늘지_않는다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.menu("머랭롤");

		service.runOnce();

		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("0");
	}

	@Test
	void 전송_실패는_시도_횟수를_세지_않아_네_번_실패해도_다시_보낸다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.willFail(ClassifierException.Kind.TRANSPORT);

		for (int i = 0; i < 4; i++) {
			assertThat(service.runOnce().getClassifyStatus()).isEqualTo("FAILED");
		}

		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("0");
		assertThat(classifier.received()).containsExactly("머랭롤", "머랭롤", "머랭롤", "머랭롤");
	}

	@Test
	void 내용_실패는_시도_횟수를_올리고_세_번_뒤에는_보내지_않는다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.willFail(ClassifierException.Kind.BAD_CONTENT);

		for (int i = 0; i < 3; i++) {
			assertThat(service.runOnce().getClassifyStatus()).isEqualTo("FAILED");
		}
		assertThat(service.runOnce().getClassifyStatus()).isEqualTo("OK"); // 더 보낼 단어가 없다

		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("3");
		assertThat(classifier.received()).containsExactly("머랭롤", "머랭롤", "머랭롤");
	}

	private static String 단어(int i) {
		return "가나다" + (char) ('가' + i) + "롤";
	}

	/** 단어0..44 = 건수 같음(8건) → 단어 오름차순. 10건짜리 하나를 앞에 둔다. */
	private List<String> 단어_45개_준비() {
		List<BlogPost> posts = new ArrayList<>();
		List<String> terms = new ArrayList<>();
		for (int i = 0; i < 45; i++) {
			terms.add(단어(i));
			posts.addAll(글(단어(i), 8, TODAY, "t" + i + "-"));
		}
		source.willReturn("디저트", 1, posts);
		return terms;
	}

	@Test
	void 단어_45개는_20_20_5개씩_건수_내림차순_단어_오름차순으로_보낸다() {
		List<String> terms = 단어_45개_준비();
		source.willReturn("신상 디저트", 1, 글(단어(44), 2, TODAY, "x")); // 44번이 10건이 되어 맨 앞
		List<String> expected = new ArrayList<>();
		expected.add(단어(44));
		expected.addAll(terms.subList(0, 44));

		DiscoveryRun run = service.runOnce();

		assertThat(classifier.batches()).hasSize(3);
		assertThat(classifier.batches().stream().map(List::size)).containsExactly(20, 20, 5);
		assertThat(classifier.batches().stream().flatMap(List::stream)).containsExactlyElementsOf(expected);
		assertThat(run.getTermsClassified()).isEqualTo(45);
		assertThat(run.getClassifyStatus()).isEqualTo("OK");
	}

	@Test
	void 두_번째_묶음이_전송_실패하면_첫_묶음만_저장하고_멈춘다() {
		단어_45개_준비();
		classifier.failOnCall(2, ClassifierException.Kind.TRANSPORT);

		DiscoveryRun run = service.runOnce();

		assertThat(classifier.batches()).hasSize(2);
		assertThat(run.getClassifyStatus()).isEqualTo("FAILED");
		assertThat(run.getTermsClassified()).isEqualTo(20);
		assertThat(jdbc.queryForObject("select count(*) from discovery_terms where classification <> 'UNCLASSIFIED'",
			Integer.class)).isEqualTo(20);
		assertThat(jdbc.queryForObject("select sum(classify_attempts) from discovery_terms", Integer.class)).isZero();
	}

	@Test
	void 두_번째_묶음이_내용_실패하면_나머지는_저장하고_그_묶음만_시도_횟수를_올린다() {
		List<String> terms = 단어_45개_준비();
		classifier.failOnCall(2, ClassifierException.Kind.BAD_CONTENT);

		DiscoveryRun run = service.runOnce();

		assertThat(classifier.batches()).hasSize(3);
		assertThat(run.getClassifyStatus()).isEqualTo("FAILED");
		assertThat(run.getTermsClassified()).isEqualTo(25);
		for (int i = 0; i < 45; i++) {
			boolean second = i >= 20 && i < 40;
			assertThat(값("classify_attempts", terms.get(i))).isEqualTo(second ? "1" : "0");
			assertThat(값("classification", terms.get(i))).isEqualTo(second ? "UNCLASSIFIED" : "NOT_MENU");
		}
	}

	@Test
	void 보내지_않은_단어의_답은_무시한다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		jdbc.update("insert into discovery_terms (term, first_seen_date) values ('엉뚱한단어', ?)", TODAY);
		jdbc.update("insert into discovery_term_daily (term_id, post_date, post_count) "
			+ "select id, ?, 1 from discovery_terms where term = '엉뚱한단어'", java.sql.Date.valueOf(TODAY));
		classifier.alsoAnswer("엉뚱한단어", true);

		DiscoveryRun run = service.runOnce();

		assertThat(run.getTermsClassified()).isEqualTo(1);
		assertThat(값("classification", "엉뚱한단어")).isEqualTo("UNCLASSIFIED");
		assertThat(값("classification", "머랭롤")).isEqualTo("NOT_MENU");
	}

	@Test
	void 분류기가_꺼져_있으면_수집만_한다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.setAvailable(false);

		DiscoveryRun run = service.runOnce();

		assertThat(run.getClassifyStatus()).isEqualTo("SKIPPED");
		assertThat(run.getCollectStatus()).isEqualTo("OK");
		assertThat(건수("머랭롤")).isEqualTo(8);
		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("0");
	}

	@Test
	void 분류기가_실패하면_FAILED로_기록한다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.willFail();

		DiscoveryRun run = service.runOnce();

		assertThat(값("classify_attempts", "머랭롤")).isEqualTo("0");
		assertThat(run.getClassifyStatus()).isEqualTo("FAILED");
		assertThat(run.getCollectStatus()).isEqualTo("OK");
		assertThat(건수("머랭롤")).isEqualTo(8);
		assertThat(runs.findFirstByOrderByIdDesc()).get().extracting(DiscoveryRun::getClassifyStatus)
			.isEqualTo("FAILED");
	}

	@Test
	void 네이버가_실패해도_분류는_한다() {
		source.willReturn("디저트", 1, 글("머랭롤", 8, TODAY, "a"));
		classifier.setAvailable(false);
		service.runOnce();
		classifier.setAvailable(true);
		classifier.menu("머랭롤");
		source.willFail(Reason.RATE_LIMITED);

		DiscoveryRun run = service.runOnce();

		assertThat(run.getCollectStatus()).isEqualTo("RATE_LIMITED");
		assertThat(run.getClassifyStatus()).isEqualTo("OK");
		assertThat(값("classification", "머랭롤")).isEqualTo("MENU");
	}

	@Test
	void 네이버_일별_한도_초과는_RATE_LIMITED로_기록한다() {
		source.willFail(Reason.DAILY_QUOTA);

		assertThat(service.runOnce().getCollectStatus()).isEqualTo("RATE_LIMITED");
	}

	@Test
	void 네이버_인증_실패와_일반_실패는_각각_기록한다() {
		source.willFail(Reason.AUTH_FAILED);
		assertThat(service.runOnce().getCollectStatus()).isEqualTo("AUTH_FAILED");
		source.willFail(Reason.FAILED);
		assertThat(service.runOnce().getCollectStatus()).isEqualTo("FAILED");
		assertThat(source.calls()).isEqualTo(2);
	}

	@Test
	void 키가_없으면_수집을_건너뛴다() {
		source.setAvailable(false);

		DiscoveryRun run = service.runOnce();

		assertThat(run.getCollectStatus()).isEqualTo("SKIPPED");
		assertThat(source.calls()).isZero();
	}

	@Test
	void 제목_예시는_세_개까지_100자로() {
		String long100 = "머랭롤 " + "a".repeat(150);
		source.willReturn("디저트", 1, List.of(
			new BlogPost("https://blog.example/1", long100, TODAY, ""),
			new BlogPost("https://blog.example/2", long100, TODAY, ""),
			new BlogPost("https://blog.example/3", "머랭롤 <b>둘째</b>", TODAY, ""),
			new BlogPost("https://blog.example/4", "머랭롤 셋째", TODAY, ""),
			new BlogPost("https://blog.example/5", "머랭롤 넷째", TODAY, "")));

		service.runOnce();
		service.runOnce();

		String joined = jdbc.queryForObject(
			"select array_to_string(example_titles, '|') from discovery_terms where term = '머랭롤'", String.class);
		assertThat(joined).isEqualTo(long100.substring(0, 100) + "|머랭롤 둘째|머랭롤 셋째");
	}

	@Test
	void 미래_날짜와_35일_넘은_글은_버린다() {
		source.willReturn("디저트", 1, List.of(
			new BlogPost("https://blog.example/future", "머랭롤", TODAY.plusDays(1), ""),
			new BlogPost("https://blog.example/old", "머랭롤", TODAY.minusDays(36), ""),
			new BlogPost("https://blog.example/edge", "머랭롤", TODAY.minusDays(35), ""),
			new BlogPost("https://blog.example/today", "머랭롤", TODAY, "")));

		DiscoveryRun run = service.runOnce();

		assertThat(run.getPostsFetched()).isEqualTo(4);
		assertThat(run.getNewPosts()).isEqualTo(2);
		assertThat(개수("discovery_posts")).isEqualTo(2);
		assertThat(건수("머랭롤")).isEqualTo(2);
		assertThat(값("first_seen_date", "머랭롤")).isEqualTo("2026-11-17");
	}

	@Test
	void 오래된_건수와_쓸모없는_단어를_지운다() {
		List<BlogPost> posts = new ArrayList<>(글("머랭롤", 8, TODAY, "a"));
		posts.addAll(글("성수", 1, TODAY, "b"));
		source.willReturn("디저트", 1, posts);
		classifier.menu("머랭롤");
		jdbc.update("insert into discovery_terms (term, first_seen_date, decision) values ('무시단어', ?, 'DISMISSED')",
			TODAY);
		service.runOnce();
		assertThat(개수("discovery_term_daily")).isEqualTo(2);

		source.reset();
		clock.advance(Duration.ofDays(40));
		service.runOnce();

		assertThat(개수("discovery_term_daily")).isZero();
		assertThat(개수("discovery_posts")).isZero();
		assertThat(jdbc.queryForList("select term from discovery_terms order by term", String.class))
			.containsExactly("머랭롤", "무시단어");
	}

	@Test
	void 실행_기록은_30건만_남긴다() {
		for (int i = 0; i < 32; i++) {
			service.runOnce();
		}

		assertThat(개수("discovery_runs")).isEqualTo(30);
		assertThat(jdbc.queryForObject("select min(id) from discovery_runs", Long.class)).isEqualTo(3L);
		assertThat(runs.findFirstByOrderByIdDesc()).isPresent();
	}

	@Test
	void 시작과_끝_시각과_상태가_기록된다() {
		DiscoveryRun run = service.runOnce();

		assertThat(run.getStartedAt()).isEqualTo(Instant.parse("2026-12-22T01:00:00Z"));
		assertThat(run.getFinishedAt()).isNotNull();
		assertThat(Map.of("c", run.getCollectStatus(), "k", run.getClassifyStatus()))
			.containsEntry("c", "OK").containsEntry("k", "OK");
	}
}
