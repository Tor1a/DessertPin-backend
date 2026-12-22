package com.dessertpin.discovery;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DiscoveryTermRepository extends JpaRepository<DiscoveryTerm, Long> {

	/** 결정 직전에 행을 잠가, 같은 후보에 대한 동시 결정이 하나만 통과하게 한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from DiscoveryTerm t where t.id = :id")
	Optional<DiscoveryTerm> findByIdForUpdate(@Param("id") Long id);
}
