package com.dessertpin.area;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AreaRepository extends JpaRepository<Area, Integer> {

	boolean existsBySlug(String slug);

	List<Area> findAllByOrderByIdAsc();
}
