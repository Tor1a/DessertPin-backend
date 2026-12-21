package com.dessertpin.store;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreRepository extends JpaRepository<Store, UUID> {

	@EntityGraph(attributePaths = "areas")
	List<Store> findAllByOrderByCreatedAtDescIdDesc();

	@EntityGraph(attributePaths = "areas")
	Optional<Store> findWithAreasById(UUID id);
}
