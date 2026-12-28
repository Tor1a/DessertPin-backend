package com.dessertpin.menu;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MenuStatusChangeRepository extends JpaRepository<MenuStatusChange, Long> {

	Optional<MenuStatusChange> findFirstByMenuIdOrderByChangedAtDescIdDesc(Integer menuId);

	List<MenuStatusChange> findTop20ByMenuIdOrderByChangedAtDescIdDesc(Integer menuId);
}
