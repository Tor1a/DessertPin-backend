package com.dessertpin.discovery;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscoveryRunRepository extends JpaRepository<DiscoveryRun, Long> {

	Optional<DiscoveryRun> findFirstByOrderByIdDesc();
}
