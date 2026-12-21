package com.dessertpin.menu;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuRepository extends JpaRepository<Menu, Integer> {

	boolean existsByName(String name);

	boolean existsBySlug(String slug);

	Optional<Menu> findBySlug(String slug);

	List<Menu> findAllByOrderByIdDesc();

	List<Menu> findAllByStatusInOrderByIdAsc(java.util.Collection<MenuStatus> statuses);

	@Query("""
		select m from Menu m
		where m.status in (com.dessertpin.menu.MenuStatus.TRENDING,
		                   com.dessertpin.menu.MenuStatus.STEADY,
		                   com.dessertpin.menu.MenuStatus.FADING)
		order by m.trendingAt desc nulls last, m.id desc
		""")
	List<Menu> findPublicListed();

	@Query("""
		select m from Menu m
		where m.status = :status
		order by m.trendingAt desc nulls last, m.id desc
		""")
	List<Menu> findPublicListedByStatus(@Param("status") MenuStatus status);

	/** 이 매장이 판매 관계를 가진 메뉴(숨김·종료 포함). */
	@Query("""
		select m from Menu m
		where m.id in (select sm.menuId from com.dessertpin.survey.StoreMenu sm where sm.storeId = :storeId)
		""")
	List<Menu> findAllSoldByStore(@Param("storeId") java.util.UUID storeId);
}
