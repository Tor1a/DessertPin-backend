package com.dessertpin.store;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.area.UnknownAreaException;
import com.dessertpin.store.dto.CreateStoreRequest;
import com.dessertpin.store.dto.UpdateStoreRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StoreService {

	private final StoreRepository repository;
	private final AreaRepository areaRepository;

	@Transactional
	public Store create(CreateStoreRequest request) {
		Set<Area> areas = resolveAreas(request.areaIds());
		return repository.save(Store.create(request.name(), request.address(), request.lat(), request.lng(),
				request.instagramHandle(), areas));
	}

	@Transactional
	public Store update(UUID id, UpdateStoreRequest patch) {
		Store store = repository.findWithAreasById(id).orElseThrow(() -> new StoreNotFoundException(id));
		if (patch.name() != null) {
			store.rename(patch.name());
		}
		if (patch.address() != null) {
			store.changeAddress(patch.address());
		}
		if (patch.lat() != null || patch.lng() != null) {
			store.moveTo(patch.lat() != null ? patch.lat() : store.getLat(),
					patch.lng() != null ? patch.lng() : store.getLng());
		}
		if (patch.instagramHandle() != null) {
			store.changeInstagramHandle(patch.instagramHandle().isEmpty() ? null : patch.instagramHandle());
		}
		if (patch.storeType() != null) {
			store.changeStoreType(patch.storeType());
		}
		if (patch.checkTier() != null) {
			store.changeCheckTier(patch.checkTier());
		}
		if (patch.status() != null) {
			store.changeStatus(patch.status());
		}
		if (patch.published() != null) {
			store.changePublished(patch.published());
		}
		if (patch.areaIds() != null) {
			store.replaceAreas(resolveAreas(patch.areaIds()));
		}
		return store;
	}

	public List<Store> findAll() {
		return repository.findAllByOrderByCreatedAtDescIdDesc();
	}

	private Set<Area> resolveAreas(List<Integer> areaIds) {
		if (areaIds == null || areaIds.isEmpty()) {
			return Set.of();
		}
		Set<Integer> wanted = new HashSet<>(areaIds);
		List<Area> found = areaRepository.findAllById(wanted);
		if (found.size() != wanted.size()) {
			throw new UnknownAreaException("없는 상권이 포함되어 있습니다: " + areaIds);
		}
		return new HashSet<>(found);
	}
}
