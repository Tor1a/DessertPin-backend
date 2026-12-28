package com.dessertpin.search.decision;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SearchDecisionRepository extends JpaRepository<SearchDecision, String> {

	/** 검색어의 처리 기록을 선점한다. 이미 있으면 0. 동시에 처리하면 뒤의 것은 앞의 것이 끝난 뒤 0을 받는다. */
	@Modifying(flushAutomatically = true)
	@Query(value = """
			insert into search_query_decisions(query_normalized, action, searches_at_decision, decided_at)
			values (:query, :action, :searches, :decidedAt)
			on conflict (query_normalized) do nothing
			""", nativeQuery = true)
	int claim(@Param("query") String query, @Param("action") String action, @Param("searches") int searches,
			@Param("decidedAt") Instant decidedAt);

	@Modifying
	@Query("update SearchDecision d set d.menuId = :menuId where d.queryNormalized = :query")
	void linkMenu(@Param("query") String query, @Param("menuId") Integer menuId);

	@Query(value = """
			select count(*) from search_events
			where query_normalized = :query and result_count = 0 and created_at >= :since
			""", nativeQuery = true)
	int countUnmatchedSearches(@Param("query") String query, @Param("since") Instant since);

	List<SearchDecision> findTop50ByOrderByDecidedAtDescQueryNormalizedAsc();

	@Modifying
	@Query("delete from SearchDecision d where d.queryNormalized = :query")
	int deleteByQuery(@Param("query") String query);
}
