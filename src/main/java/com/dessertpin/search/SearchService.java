package com.dessertpin.search;

import com.dessertpin.menu.TermNormalizer;
import com.dessertpin.search.dto.SearchResponse;
import com.dessertpin.search.dto.UnmatchedSearch;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchService {

	private static final int MIN_LENGTH = 2;
	private static final int MAX_LENGTH = 30;
	private static final Duration UNMATCHED_WINDOW = Duration.ofDays(30);

	private final SearchQueryRepository queries;
	private final SearchEventRecorder recorder;
	private final Clock clock;

	/** 검색할 수 있는 검색어면 정규화한 값, 아니면 null. PostgreSQL이 받지 못하는 NUL 문자도 거른다. */
	static String normalizeQuery(String raw) {
		if (raw == null || raw.indexOf('\0') >= 0) {
			return null;
		}
		String query;
		try {
			query = TermNormalizer.normalize(raw);
		} catch (IllegalArgumentException e) {
			return null;
		}
		int length = query.codePointCount(0, query.length());
		return length < MIN_LENGTH || length > MAX_LENGTH ? null : query;
	}

	// 트랜잭션을 걸지 않는다. 기록이 실패해도 검색 결과는 돌려줘야 한다.
	public SearchResponse search(String raw) {
		String query = normalizeQuery(raw);
		if (query == null) {
			return new SearchResponse(null, List.of());
		}
		List<SearchQueryRepository.Match> matches = queries.findMenus(query);
		Integer onlyMenuId = matches.size() == 1 ? matches.getFirst().menuId() : null;
		recorder.record(query, matches.size(), onlyMenuId);
		return new SearchResponse(query, matches.stream().map(SearchQueryRepository.Match::result).toList());
	}

	public List<UnmatchedSearch> unmatched() {
		return queries.findUnmatched(Instant.now(clock).minus(UNMATCHED_WINDOW));
	}
}
