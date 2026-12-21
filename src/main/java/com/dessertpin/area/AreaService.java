package com.dessertpin.area;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AreaService {

	private final AreaRepository repository;

	@Transactional
	public Area create(String slug, String name, double centerLat, double centerLng) {
		if (repository.existsBySlug(slug)) {
			throw new DuplicateAreaException("이미 있는 slug입니다: " + slug);
		}
		try {
			return repository.saveAndFlush(Area.create(slug, name, centerLat, centerLng));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateAreaException("이미 있는 slug입니다: " + slug, e);
		}
	}

	public List<Area> findAll() {
		return repository.findAllByOrderByIdAsc();
	}
}
