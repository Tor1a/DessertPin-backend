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
}
