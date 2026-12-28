package com.dessertpin.discovery;

import com.dessertpin.discovery.dto.DiscoveryListResponse;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DiscoveryQueryService {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	// 최근 7일 = 오늘-6..오늘, 직전 7일 = 오늘-13..오늘-7. 이미 등록된 이름·별칭은 뺀다.
	private static final String ITEMS_SQL = """
			select t.id, t.term, t.first_seen_date, t.example_titles,
			       coalesce(sum(d.post_count) filter (where d.post_date >= ?::date - 6 and d.post_date <= ?::date), 0) as recent,
			       coalesce(sum(d.post_count) filter (where d.post_date >= ?::date - 13 and d.post_date <= ?::date - 7), 0) as previous
			from discovery_terms t
			left join discovery_term_daily d on d.term_id = t.id and d.post_date >= ?::date - 13
			where t.classification = 'MENU' and t.decision = 'PENDING'
			  and not exists (select 1 from menu_terms m where m.term_normalized = t.term)
			group by t.id
			having coalesce(sum(d.post_count) filter (where d.post_date >= ?::date - 6 and d.post_date <= ?::date), 0) >= ?
			order by recent desc, t.term asc
			""";

	private final JdbcTemplate jdbc;
	private final DiscoveryRunRepository runs;
	private final DiscoveryRunner runner;
	private final DiscoveryProperties properties;
	private final Clock clock;

	/** 새 후보 화면이 지금 보여주는 검토 대기 단어. 최근 7일 글이 많은 순이다. */
	public List<DiscoveryListResponse.Item> pendingTerms() {
		LocalDate today = LocalDate.now(clock.withZone(SEOUL));
		return jdbc.query(ITEMS_SQL, (rs, i) -> new DiscoveryListResponse.Item(
				rs.getLong("id"), rs.getString("term"), rs.getInt("recent"), rs.getInt("previous"),
				rs.getObject("first_seen_date", LocalDate.class), titles(rs.getArray("example_titles"))),
				today, today, today, today, today, today, today, properties.minPosts());
	}

	public DiscoveryListResponse list() {
		DiscoveryListResponse.LastRun last = runs.findFirstByOrderByIdDesc()
				.map(r -> new DiscoveryListResponse.LastRun(r.getStartedAt(), r.getFinishedAt(), r.getPostsFetched(),
						r.getNewPosts(), r.getTermsClassified(), r.getCollectStatus(), r.getClassifyStatus()))
				.orElse(null);
		return new DiscoveryListResponse(runner.isRunning(), properties.minPosts(), last, pendingTerms());
	}

	private static List<String> titles(Array array) throws SQLException {
		if (array == null) {
			return List.of();
		}
		return List.of((String[]) array.getArray());
	}
}
