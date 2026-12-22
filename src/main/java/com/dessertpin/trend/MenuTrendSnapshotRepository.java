package com.dessertpin.trend;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MenuTrendSnapshotRepository extends JpaRepository<MenuTrendSnapshot, MenuTrendSnapshot.Key> {

	default Optional<MenuTrendSnapshot> find(Integer menuId, String source) {
		return findById(new MenuTrendSnapshot.Key(menuId, source));
	}
}
