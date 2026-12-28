package com.dessertpin.survey;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreMenuRepository extends JpaRepository<StoreMenu, UUID> {

	/** 기본 행(display_name 없음)만 찾는다. */
	Optional<StoreMenu> findByStoreIdAndMenuIdAndDisplayNameIsNull(UUID storeId, Integer menuId);

	/** 표시 이름이 있는 행까지 본다. */
	boolean existsByStoreIdAndMenuId(UUID storeId, Integer menuId);
}
