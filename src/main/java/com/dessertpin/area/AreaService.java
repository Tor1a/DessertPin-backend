package com.dessertpin.area;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AreaService {

	private final AreaRepository repository;
	private final JdbcTemplate jdbc;

	@Transactional
	public Area create(String slug, String name, double centerLat, double centerLng) {
		if (ReservedAreaSlugs.contains(slug)) {
			throw new ReservedAreaSlugException("쓸 수 없는 상권 주소입니다: " + slug);
		}
		if (repository.existsBySlug(slug)) {
			throw new DuplicateAreaException("이미 있는 slug입니다: " + slug);
		}
		try {
			return repository.saveAndFlush(Area.create(slug, name, centerLat, centerLng));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateAreaException("이미 있는 slug입니다: " + slug, e);
		}
	}

	/** 연결된 매장이 없을 때만 지운다. 도착 알림 신청이 있으면 지우지 않고, 검색 기록은 상권만 비운다. */
	@Transactional
	public void delete(Integer id) {
		Area area = repository.findById(id).orElseThrow(() -> new AreaNotFoundException(id));
		int stores = jdbc.queryForObject("select count(*) from store_areas where area_id = ?", Integer.class, id);
		if (stores > 0) {
			throw new AreaInUseException(stores);
		}
		int alerts = jdbc.queryForObject("select count(*) from arrival_alerts where area_id = ?", Integer.class, id);
		if (alerts > 0) {
			throw new AreaInUseException("이 상권에 도착 알림 신청이 " + alerts + "건 있습니다.");
		}
		jdbc.update("update search_events set area_id = null where area_id = ?", id);
		repository.delete(area);
		repository.flush();
	}

	public List<Area> findAll() {
		return repository.findAllByOrderByIdAsc();
	}
}
