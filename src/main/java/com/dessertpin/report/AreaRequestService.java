package com.dessertpin.report;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.common.HourlyCap;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.place.PlaceQueryRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 판매처 없는 상권×메뉴의 조사 요청. 공개 상태·판매 관계·신호는 바꾸지 않는다. */
@Service
public class AreaRequestService {

	/** 익명 요청이 표를 끝없이 늘리지 못하게 하는 전체 저장 한도. */
	private static final int MAX_PER_HOUR = 300;

	private static final int MAX_PER_ADDRESS_PER_HOUR = 10;
	private static final int MAX_PER_VISITOR_PER_DAY = 10;
	private static final Duration VISITOR_WINDOW = Duration.ofHours(24);
	private static final Duration DUPLICATE_WINDOW = Duration.ofDays(30);

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final MenuService menus;
	private final AreaRepository areas;
	private final PlaceQueryRepository places;
	private final HourlyCap cap;
	// 제보와 한도를 나눠 쓰지 않도록 따로 센다.
	private final AddressRateLimiter addresses = new AddressRateLimiter(MAX_PER_ADDRESS_PER_HOUR);

	@Autowired
	public AreaRequestService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places) {
		this(jdbc, clock, menus, areas, places, MAX_PER_HOUR);
	}

	AreaRequestService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places, int maxPerHour) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.menus = menus;
		this.areas = areas;
		this.places = places;
		this.cap = new HourlyCap(maxPerHour);
	}

	/** 저장하지 않는 경우는 모두 조용히 버린다. */
	@Transactional
	public void record(AreaRequest req, boolean admin, String userAgent, String address) {
		if (ReportService.ignored(admin, userAgent)) {
			return;
		}
		// 제보처럼 보관한 메뉴는 조사 대상이 아니다.
		Optional<Menu> menu = menus.findPublicBySlug(req.menuSlug())
				.filter(m -> m.getStatus() != MenuStatus.ARCHIVED);
		Optional<Area> area = areas.findBySlug(req.areaSlug());
		if (menu.isEmpty() || area.isEmpty()) {
			return;
		}
		int menuId = menu.get().getId();
		int areaId = area.get().getId();
		if (places.countPublicStores(menuId, areaId) > 0) {
			return;
		}
		Instant now = Instant.now(clock);

		// 같은 방문자의 요청이 동시에 와도 중복·한도 검사를 통과하지 못하게 트랜잭션이 끝날 때까지 줄 세운다.
		jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
		}, req.visitorId().toString());
		// 중복과 방문자 한도에 걸린 요청이 주소·전체 한도를 쓰지 않도록 먼저 확인한다.
		boolean duplicate = jdbc.queryForObject("""
				select exists (select 1 from area_requests
				where visitor_id = ? and area_id = ? and menu_id = ? and created_at > ?)
				""", Boolean.class, req.visitorId(), areaId, menuId,
				now.minus(DUPLICATE_WINDOW).atOffset(ZoneOffset.UTC));
		if (duplicate
				|| jdbc.queryForObject("select count(*) from area_requests where visitor_id = ? and created_at > ?",
						Integer.class, req.visitorId(),
						now.minus(VISITOR_WINDOW).atOffset(ZoneOffset.UTC)) >= MAX_PER_VISITOR_PER_DAY
				|| !addresses.tryAcquire(address, now, () -> cap.tryAcquire(now))) {
			return;
		}
		jdbc.update("insert into area_requests(area_id, menu_id, visitor_id, created_at) values (?, ?, ?, ?)",
				areaId, menuId, req.visitorId(), now.atOffset(ZoneOffset.UTC));
	}
}
