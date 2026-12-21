package com.dessertpin.survey;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuCheckRepository extends JpaRepository<MenuCheck, Long> {

	@Query("select distinct c.storeId from MenuCheck c where c.checkSessionId = :sessionId")
	List<UUID> findStoreIdsBySessionId(@Param("sessionId") UUID sessionId);

	/** 이 매장·메뉴의 가장 최근 조사 중 INCONCLUSIVE가 아닌 것. */
	Optional<MenuCheck> findFirstByStoreIdAndMenuIdAndResultNotOrderByCheckedAtDescIdDesc(UUID storeId,
			Integer menuId, CheckResult excluded);
}
