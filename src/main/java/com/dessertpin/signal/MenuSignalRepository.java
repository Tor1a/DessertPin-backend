package com.dessertpin.signal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuSignalRepository extends JpaRepository<MenuSignal, Long> {

	List<MenuSignal> findAllByMenuIdOrderByObservedAtDescIdDesc(Integer menuId);

	List<MenuSignal> findAllByMenuId(Integer menuId);

	List<MenuSignal> findAllByMenuIdIn(Collection<Integer> menuIds);

	Optional<MenuSignal> findByIdAndMenuId(Long id, Integer menuId);

	@Query("select min(s.observedAt) from MenuSignal s where s.menuId = :menuId")
	Optional<Instant> findEarliestObservedAt(@Param("menuId") Integer menuId);
}
