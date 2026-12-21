package com.dessertpin.menu;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuTermRepository extends JpaRepository<MenuTerm, Long> {

	List<MenuTerm> findAllByMenuIdOrderByIdAsc(Integer menuId);

	Optional<MenuTerm> findByIdAndMenuId(Long id, Integer menuId);

	Optional<MenuTerm> findByTermNormalizedAndRelation(String termNormalized, TermRelation relation);

	boolean existsByMenuIdAndTermNormalizedAndRelation(Integer menuId, String termNormalized, TermRelation relation);

	@Modifying(flushAutomatically = true, clearAutomatically = false)
	@Query("delete from MenuTerm t where t.menuId = :menuId and t.termNormalized = :term and t.relation = :relation")
	int deleteByMenuAndTerm(@Param("menuId") Integer menuId, @Param("term") String term,
			@Param("relation") TermRelation relation);
}
