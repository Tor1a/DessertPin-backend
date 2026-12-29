package com.dessertpin.usage;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.common.HourlyCap;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.place.PlaceQueryRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsageEventService {

	/** 익명 요청이 테이블을 끝없이 늘리지 못하게 하는 전체 저장 한도. */
	static final int MAX_EVENTS_PER_HOUR = 5000;

	private static final Pattern BOT = Pattern.compile("(?i)bot|crawler|spider|preview");
	private static final Duration DUPLICATE_WINDOW = Duration.ofMinutes(30);

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final MenuService menus;
	private final AreaRepository areas;
	private final PlaceQueryRepository places;
	private final HourlyCap cap;

	@Autowired
	public UsageEventService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places) {
		this(jdbc, clock, menus, areas, places, MAX_EVENTS_PER_HOUR);
	}

	UsageEventService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places, int maxEventsPerHour) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.menus = menus;
		this.areas = areas;
		this.places = places;
		this.cap = new HourlyCap(maxEventsPerHour);
	}

	@Transactional
	public void record(UsageEventRequest req, boolean admin, String userAgent) {
		if (admin || (userAgent != null && BOT.matcher(userAgent).find())) {
			return;
		}
		UsageEventType type = req.type();
		Integer menuId = null;
		if (!type.isFavorite()) {
			menuId = menus.findPublicBySlug(req.menuSlug()).map(Menu::getId).orElse(null);
			if (menuId == null) {
				return;
			}
		}
		// 종류에 필요 없는 값은 버린다. 남기면 같은 행동이 다른 조합으로 여러 번 저장된다.
		Integer areaId = null;
		if (type != UsageEventType.MENU_VIEW && !type.isFavorite() && req.areaSlug() != null) {
			areaId = areas.findBySlug(req.areaSlug()).map(Area::getId).orElse(null);
			if (areaId == null) {
				return;
			}
		}
		UUID storeId = type.isClick() ? req.storeId() : null;
		if (storeId != null && !places.sellsPublicly(menuId, storeId)) {
			return;
		}
		Integer storeCount = type == UsageEventType.AREA_MENU_VIEW
				? places.countPublicStores(menuId, areaId)
				: null;

		// 같은 방문자의 요청이 동시에 와도 중복 검사를 통과하지 못하게 트랜잭션이 끝날 때까지 줄 세운다.
		jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
		}, req.visitorId().toString());
		Instant now = Instant.now(clock);
		// 중복은 한도를 쓰지 않도록 저장할 행인지 먼저 확인한다.
		boolean duplicate = jdbc.queryForObject("""
				select exists (
				  select 1 from usage_events
				  where visitor_id = ? and created_at > ? and event_type = ?
				    and menu_id is not distinct from ?::int
				    and area_id is not distinct from ?::int and store_id is not distinct from ?::uuid)
				""", Boolean.class, req.visitorId(), now.minus(DUPLICATE_WINDOW).atOffset(ZoneOffset.UTC), type.name(),
				menuId, areaId, storeId);
		if (duplicate || !cap.tryAcquire(now)) {
			return;
		}
		jdbc.update("""
				insert into usage_events(visitor_id, event_type, menu_id, area_id, store_id, public_store_count, created_at)
				values (?, ?, ?, ?, ?, ?, ?)
				""", req.visitorId(), type.name(), menuId, areaId, storeId, storeCount,
				now.atOffset(ZoneOffset.UTC));
	}
}
