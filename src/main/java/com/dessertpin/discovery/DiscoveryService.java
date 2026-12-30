package com.dessertpin.discovery;

import com.dessertpin.trend.TrendSourceException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 수집 → 집계 → 분류 → 정리를 한 번 실행한다. 세 단계는 각자 트랜잭션이고, 분류기 호출(LLM)은 트랜잭션 밖에서 한다.
 * 단계의 실패는 상태로 기록하고 예외를 던지지 않는다. 로그에는 건수와 상태만 남긴다.
 */
@Service
public class DiscoveryService {

	private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final int RETENTION_DAYS = 35;
	private static final int RECENT_DAYS = 7;
	private static final int BATCH_SIZE = 20;
	private static final int MAX_ATTEMPTS = 3;
	private static final int MAX_EXAMPLES = 3;
	private static final int EXAMPLE_LENGTH = 100;
	private static final int KEEP_RUNS = 30;

	private final JdbcTemplate jdbc;
	private final TransactionTemplate tx;
	private final BlogTitleSource source;
	private final TermClassifier classifier;
	private final DiscoveryRunRepository runs;
	private final DiscoveryProperties properties;
	private final Clock clock;

	public DiscoveryService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, BlogTitleSource source,
			TermClassifier classifier, DiscoveryRunRepository runs, DiscoveryProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.tx = new TransactionTemplate(transactionManager);
		this.source = source;
		this.classifier = classifier;
		this.runs = runs;
		this.properties = properties;
		this.clock = clock;
	}

	private record Collected(List<BlogPost> posts, String status) {
	}

	private record Ingested(int newPosts) {
	}

	private record Classified(int count, String status) {
	}

	private record Target(long id, String term) {
	}

	public DiscoveryRun runOnce() {
		Instant startedAt = clock.instant();
		LocalDate today = LocalDate.now(clock.withZone(SEOUL));

		Collected result;
		try {
			result = collect();
		}
		catch (RuntimeException e) {
			log.warn("후보 수집 실패: type={}", e.getClass().getSimpleName());
			result = new Collected(List.of(), "FAILED");
		}
		Collected collected = result;
		String collectStatus = collected.status();
		int fetched = collected.posts().size();
		int newPosts = 0;
		try {
			newPosts = tx.execute(s -> ingest(collected.posts(), today)).newPosts();
		}
		catch (RuntimeException e) {
			log.warn("후보 집계 실패: type={}", e.getClass().getSimpleName());
			collectStatus = "FAILED";
		}

		Classified classified;
		try {
			classified = classify(today);
		}
		catch (RuntimeException e) {
			log.warn("후보 분류 실패: type={}", e.getClass().getSimpleName());
			classified = new Classified(0, "FAILED");
		}

		try {
			tx.executeWithoutResult(s -> prune(today));
		}
		catch (RuntimeException e) {
			log.warn("후보 정리 실패: type={}", e.getClass().getSimpleName());
		}

		DiscoveryRun run = DiscoveryRun.of(startedAt, clock.instant(), fetched, newPosts, classified.count(),
			collectStatus, classified.status());
		try {
			run = runs.save(run);
			tx.executeWithoutResult(s -> jdbc.update(
				"delete from discovery_runs where id not in (select id from discovery_runs order by id desc limit ?)",
				KEEP_RUNS));
		}
		catch (RuntimeException e) {
			log.warn("후보 발견 실행 기록 저장 실패: type={}", e.getClass().getSimpleName());
		}
		log.info("후보 발견 실행 완료: 수집 {}({}건, 새 글 {}건), 분류 {}({}개)", collectStatus, fetched, newPosts,
			classified.status(), classified.count());
		return run;
	}

	// ---- 수집 ----

	/** 네트워크 호출이므로 트랜잭션 밖. 실패하면 그 자리에서 멈추고, 그때까지 받은 글은 돌려준다. */
	private Collected collect() {
		if (!source.available()) {
			return new Collected(List.of(), "SKIPPED");
		}
		List<BlogPost> posts = new ArrayList<>();
		for (String query : properties.queries()) {
			for (int page = 1; page <= properties.pagesPerQuery(); page++) {
				try {
					posts.addAll(source.fetch(query, page));
				}
				catch (TrendSourceException e) {
					return new Collected(posts, switch (e.reason()) {
						case RATE_LIMITED, DAILY_QUOTA -> "RATE_LIMITED";
						case AUTH_FAILED -> "AUTH_FAILED";
						default -> "FAILED";
					});
				}
				catch (RuntimeException e) {
					log.warn("후보 수집 중단: type={}", e.getClass().getSimpleName());
					return new Collected(posts, "FAILED");
				}
			}
		}
		return new Collected(posts, "OK");
	}

	// ---- 집계 ----

	private static final class TermAgg {
		final Map<LocalDate, Integer> daily = new HashMap<>();
		final List<String> examples = new ArrayList<>();
		LocalDate firstSeen;
	}

	private Ingested ingest(List<BlogPost> posts, LocalDate today) {
		LocalDate oldest = today.minusDays(RETENTION_DAYS);
		Timestamp seenAt = Timestamp.from(clock.instant());
		Map<String, TermAgg> aggregates = new LinkedHashMap<>();
		int newPosts = 0;
		for (BlogPost post : posts) {
			LocalDate date = post.postDate();
			if (post.link() == null || post.title() == null || date == null || date.isAfter(today)
					|| date.isBefore(oldest)) {
				continue;
			}
			int inserted = jdbc.update("insert into discovery_posts (link_hash, post_date, seen_at) values (?, ?, ?) "
				+ "on conflict do nothing", sha256(post.link()), Date.valueOf(date), seenAt);
			if (inserted != 1) {
				continue;
			}
			newPosts++;
			String example = truncate(TitleTokenizer.cleanTitle(post.title()));
			for (String token : TitleTokenizer.tokens(post.title())) {
				TermAgg agg = aggregates.computeIfAbsent(token, k -> new TermAgg());
				agg.daily.merge(date, 1, Integer::sum);
				if (agg.firstSeen == null || date.isBefore(agg.firstSeen)) {
					agg.firstSeen = date;
				}
				if (agg.examples.size() < MAX_EXAMPLES && !example.isEmpty() && !agg.examples.contains(example)) {
					agg.examples.add(example);
				}
			}
		}
		if (aggregates.isEmpty()) {
			return new Ingested(newPosts);
		}

		List<Object[]> termRows = new ArrayList<>();
		aggregates.forEach((term, agg) -> termRows.add(new Object[] { term, Date.valueOf(agg.firstSeen) }));
		jdbc.batchUpdate("insert into discovery_terms (term, first_seen_date) values (?, ?) "
			+ "on conflict (term) do update set first_seen_date = "
			+ "least(discovery_terms.first_seen_date, excluded.first_seen_date)", termRows);

		Map<String, Long> ids = termIds(new ArrayList<>(aggregates.keySet()));
		List<Object[]> dailyRows = new ArrayList<>();
		List<Object[]> exampleRows = new ArrayList<>();
		aggregates.forEach((term, agg) -> {
			long id = ids.get(term);
			agg.daily.forEach((date, count) -> dailyRows.add(new Object[] { id, Date.valueOf(date), count }));
			agg.examples.forEach(example -> exampleRows.add(new Object[] { example, id, example }));
		});
		jdbc.batchUpdate("insert into discovery_term_daily (term_id, post_date, post_count) values (?, ?, ?) "
			+ "on conflict (term_id, post_date) do update set "
			+ "post_count = discovery_term_daily.post_count + excluded.post_count", dailyRows);
		jdbc.batchUpdate("update discovery_terms set example_titles = array_append(example_titles, ?) "
			+ "where id = ? and cardinality(example_titles) < " + MAX_EXAMPLES
			+ " and not (? = any(example_titles))", exampleRows);
		return new Ingested(newPosts);
	}

	private Map<String, Long> termIds(List<String> terms) {
		Map<String, Long> ids = new HashMap<>();
		jdbc.query(con -> {
			var ps = con.prepareStatement("select id, term from discovery_terms where term = any(?)");
			ps.setArray(1, con.createArrayOf("text", terms.toArray()));
			return ps;
		}, rs -> {
			ids.put(rs.getString(2), rs.getLong(1));
		});
		return ids;
	}

	private static String truncate(String title) {
		if (title.codePointCount(0, title.length()) <= EXAMPLE_LENGTH) {
			return title;
		}
		return title.substring(0, title.offsetByCodePoints(0, EXAMPLE_LENGTH));
	}

	private static String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	// ---- 분류 ----

	private Classified classify(LocalDate today) {
		if (!classifier.available()) {
			return new Classified(0, "SKIPPED");
		}
		List<Target> targets = jdbc.query("""
			select t.id, t.term
			from discovery_terms t
			join (select term_id, sum(post_count) as total
			      from discovery_term_daily where post_date between ? and ? group by term_id) d on d.term_id = t.id
			where t.classification = 'UNCLASSIFIED' and t.classify_attempts < ? and d.total >= ?
			order by d.total desc, t.term asc
			limit ?
			""", (rs, i) -> new Target(rs.getLong(1), rs.getString(2)),
			Date.valueOf(today.minusDays(RECENT_DAYS - 1)), Date.valueOf(today), MAX_ATTEMPTS,
			properties.minPosts(), properties.maxClassifyPerRun());

		int classified = 0;
		boolean failed = false;
		for (int from = 0; from < targets.size(); from += BATCH_SIZE) {
			List<Target> batch = targets.subList(from, Math.min(from + BATCH_SIZE, targets.size()));
			Map<String, Long> idByTerm = new LinkedHashMap<>();
			batch.forEach(t -> idByTerm.put(t.term(), t.id()));

			Map<String, Boolean> answers;
			try {
				answers = classifier.classify(new ArrayList<>(idByTerm.keySet()));
			}
			catch (ClassifierException e) { // 응답 본문이 섞일 수 있어 메시지는 남기지 않는다.
				failed = true;
				if (e.kind() == ClassifierException.Kind.TRANSPORT) { // 응답을 못 받았으니 시도 횟수는 세지 않고 멈춘다.
					log.warn("후보 분류 중단: kind=TRANSPORT");
					break;
				}
				log.warn("후보 분류 묶음 실패: kind=BAD_CONTENT");
				tx.executeWithoutResult(s -> bumpAttempts(batch.stream().map(Target::id).toList()));
				continue;
			}
			catch (RuntimeException e) {
				log.warn("후보 분류 중단: type={}", e.getClass().getSimpleName());
				failed = true;
				break;
			}
			Timestamp now = Timestamp.from(clock.instant());
			String name = classifier.name();
			List<Object[]> rows = new ArrayList<>();
			List<Long> unanswered = new ArrayList<>();
			for (Map.Entry<String, Long> entry : idByTerm.entrySet()) { // 보내지 않은 단어의 답은 무시한다.
				Boolean menu = answers == null ? null : answers.get(entry.getKey());
				if (menu != null) {
					rows.add(new Object[] { menu ? Classification.MENU.name() : Classification.NOT_MENU.name(), now,
						name, entry.getValue() });
				}
				else {
					unanswered.add(entry.getValue());
				}
			}
			tx.executeWithoutResult(s -> {
				jdbc.batchUpdate("update discovery_terms set classification = ?, classified_at = ?, classifier = ? "
					+ "where id = ?", rows);
				bumpAttempts(unanswered);
			});
			classified += rows.size();
		}
		return new Classified(classified, failed ? "FAILED" : "OK");
	}

	private void bumpAttempts(List<Long> ids) {
		if (ids.isEmpty()) {
			return;
		}
		jdbc.update("update discovery_terms set classify_attempts = classify_attempts + 1 where id = any(?)",
			ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", ids.toArray())));
	}

	// ---- 정리 ----

	private void prune(LocalDate today) {
		Date cutoff = Date.valueOf(today.minusDays(RETENTION_DAYS));
		jdbc.update("delete from discovery_posts where post_date < ?", cutoff);
		jdbc.update("delete from discovery_term_daily where post_date < ?", cutoff);
		jdbc.update("delete from discovery_terms t where t.classification = 'UNCLASSIFIED' and t.decision = 'PENDING' "
			+ "and not exists (select 1 from discovery_term_daily d where d.term_id = t.id)");
	}
}
