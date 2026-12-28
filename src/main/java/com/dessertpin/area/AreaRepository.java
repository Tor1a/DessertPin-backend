package com.dessertpin.area;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AreaRepository extends JpaRepository<Area, Integer> {

	boolean existsBySlug(String slug);

	Optional<Area> findBySlug(String slug);

	List<Area> findAllByOrderByIdAsc();
}
