package com.dessertpin.usage;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.place.PlaceQueryRepository;
import com.dessertpin.store.StoreRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UsageEventService {

	private static final Pattern BOT = Pattern.compile("(?i)bot|crawler|spider|preview");
	private static final Duration DUPLICATE_WINDOW = Duration.ofMinutes(30);

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final MenuService menus;
	private final AreaRepository areas;
	private final StoreRepository stores;
	private final PlaceQueryRepository places;

	@Transactional
	public void record(UsageEventRequest req, boolean admin, String userAgent) {
		if (admin || (userAgent != null && BOT.matcher(userAgent).find())) {
			return;
		}
		Menu menu = menus.findPublicBySlug(req.menuSlug()).orElse(null);
		if (menu == null) {
			return;
		}
		UsageEventType type = req.type();
		// 종류에 필요 없는 값은 버린다. 남기면 같은 행동이 다른 조합으로 여러 번 저장된다.
		Integer areaId = null;
		if (type != UsageEventType.MENU_VIEW && req.areaSlug() != null) {
			areaId = areas.findBySlug(req.areaSlug()).map(Area::getId).orElse(null);
			if (areaId == null) {
				return;
			}
		}
		UUID storeId = type.isClick() ? req.storeId() : null;
		if (storeId != null && !stores.existsById(storeId)) {
			return;
		}
		Integer storeCount = type == UsageEventType.AREA_MENU_VIEW
				? places.countPublicStores(menu.getId(), areaId)
				: null;

		// 같은 방문자의 요청이 동시에 와도 중복 검사를 통과하지 못하게 트랜잭션이 끝날 때까지 줄 세운다.
		jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
		}, req.visitorId().toString());
		Instant now = Instant.now(clock);
		jdbc.update("""
				insert into usage_events(visitor_id, event_type, menu_id, area_id, store_id, public_store_count, created_at)
				select ?, ?, ?, ?::int, ?::uuid, ?::int, ?
				where not exists (
				  select 1 from usage_events
				  where visitor_id = ? and created_at > ? and event_type = ? and menu_id = ?
				    and area_id is not distinct from ?::int and store_id is not distinct from ?::uuid)
				""", req.visitorId(), type.name(), menu.getId(), areaId, storeId, storeCount,
				now.atOffset(ZoneOffset.UTC), req.visitorId(), now.minus(DUPLICATE_WINDOW).atOffset(ZoneOffset.UTC),
				type.name(), menu.getId(), areaId, storeId);
	}
}
