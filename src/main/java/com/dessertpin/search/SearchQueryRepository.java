package com.dessertpin.search;

import com.dessertpin.menu.MenuStatus;
import com.dessertpin.search.dto.CandidateMatch;
import com.dessertpin.search.dto.SearchResult;
import com.dessertpin.search.dto.UnmatchedSearch;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class SearchQueryRepository {

	private final JdbcTemplate jdbc;

	record Match(int menuId, SearchResult result) {
	}

	/**
	 * 정확 일치가 먼저, 그다음 이름순으로 20개까지. strpos를 써서 %, _, \를 글자 그대로 찾는다.
	 * DB 기본 정렬(en_US)은 한글을 가나다순으로 놓지 않아 이름은 "C" 정렬(코드값 순)을 쓴다.
	 */
	List<Match> findMenus(String query) {
		return jdbc.query("""
				select m.id, m.slug, m.name, m.status, bool_or(t.term_normalized = ?) as exact
				from menu_terms t join menus m on m.id = t.menu_id
				where m.status <> 'CANDIDATE' and strpos(t.term_normalized, ?) > 0
				group by m.id, m.slug, m.name, m.status
				order by exact desc, m.name collate "C" asc
				limit 20
				""", (rs, i) -> new Match(rs.getInt("id"), new SearchResult(rs.getString("slug"),
				rs.getString("name"), MenuStatus.valueOf(rs.getString("status")))), query, query);
	}

	/** since 이후 결과가 0건이고 아직 처리하지 않은 검색어를 많이 찾은 순(같으면 최근 순)으로 100개까지. */
	List<UnmatchedSearch> findUnmatched(Instant since) {
		return jdbc.query("""
				select query_normalized, count(*) as searches, max(created_at) as last_searched_at
				from search_events
				where result_count = 0 and created_at >= ?
				  and not exists (select 1 from search_query_decisions d
				                  where d.query_normalized = search_events.query_normalized)
				group by query_normalized
				order by searches desc, last_searched_at desc
				limit 100
				""", (rs, i) -> new UnmatchedSearch(rs.getString("query_normalized"), rs.getLong("searches"),
				rs.getObject("last_searched_at", OffsetDateTime.class).toInstant(), List.of()), since.atOffset(ZoneOffset.UTC));
	}

	/**
	 * 검색어별로 겹치는 후보 메뉴(이름순). 이름·별칭 중 하나가 검색어를 포함하거나 검색어에 포함되면 겹친다.
	 * 관리자 전용이다. 공개 경로에서 쓰지 않는다.
	 */
	Map<String, List<CandidateMatch>> findCandidateMenus(List<String> searched) {
		record Row(String query, CandidateMatch match) {
		}
		return jdbc.query("""
				select q.query, m.id, m.name
				from unnest(?) as q(query)
				join menu_terms t on t.relation = 'ALIAS'
				  and (strpos(t.term_normalized, q.query) > 0 or strpos(q.query, t.term_normalized) > 0)
				join menus m on m.id = t.menu_id
				where m.status = 'CANDIDATE'
				group by q.query, m.id, m.name
				order by m.name collate "C", m.id
				""",
				ps -> ps.setArray(1, ps.getConnection().createArrayOf("text", searched.toArray())),
				(rs, i) -> new Row(rs.getString("query"),
						new CandidateMatch("MENU", rs.getLong("id"), rs.getString("name"))))
				.stream()
				.collect(Collectors.groupingBy(Row::query, Collectors.mapping(Row::match, Collectors.toList())));
	}
}
