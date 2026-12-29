package com.dessertpin.report;

import com.dessertpin.area.Area;
import com.dessertpin.area.AreaRepository;
import com.dessertpin.common.HourlyCap;
import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuService;
import com.dessertpin.menu.MenuStatus;
import com.dessertpin.place.PlaceQueryRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

	/** 익명 요청이 검수 대기열을 끝없이 늘리지 못하게 하는 전체 저장 한도. */
	static final int MAX_REPORTS_PER_HOUR = 300;

	private static final int MAX_PER_ADDRESS_PER_HOUR = 10;
	private static final int MAX_PER_VISITOR_PER_DAY = 5;
	private static final Duration VISITOR_WINDOW = Duration.ofHours(24);
	private static final Duration DUPLICATE_WINDOW = Duration.ofDays(7);
	private static final int SEEN_ON_DAYS = 60;
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final Pattern BOT = Pattern.compile("(?i)bot|crawler|spider|preview");
	/** 눈에 보이지 않는 차이(공백, 폭 없는 문자)로 중복 검사를 피하지 못하게 지운다. */
	private static final Pattern INVISIBLE = Pattern.compile("[\\s\\p{Z}\\p{Cc}\\p{Cf}]+");

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final MenuService menus;
	private final AreaRepository areas;
	private final PlaceQueryRepository places;
	private final HourlyCap cap;
	private final AddressRateLimiter addresses = new AddressRateLimiter(MAX_PER_ADDRESS_PER_HOUR);

	@Autowired
	public ReportService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places) {
		this(jdbc, clock, menus, areas, places, MAX_REPORTS_PER_HOUR);
	}

	ReportService(JdbcTemplate jdbc, Clock clock, MenuService menus, AreaRepository areas,
			PlaceQueryRepository places, int maxReportsPerHour) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.menus = menus;
		this.areas = areas;
		this.places = places;
		this.cap = new HourlyCap(maxReportsPerHour);
	}

	/**
	 * 같은 대상을 가리키는 제보의 묶음 키. 매장이 있으면 매장, 없으면 상권과 정규화한 이름으로 정한다.
	 * storeId가 있으면 storeName과 areaId는 쓰지 않는다.
	 */
	public static String groupKey(ReportKind kind, int menuId, UUID storeId, String storeName, Integer areaId) {
		String target = storeId != null ? "s:" + storeId : "n:" + areaId + ":" + normalizeName(storeName);
		return kind.name() + ":" + menuId + ":" + target;
	}

	/** kind, menu_id, store_id, store_name, area_id 열을 담은 reports 행의 묶음 키. */
	static String groupKey(ResultSet rs) throws SQLException {
		return groupKey(ReportKind.valueOf(rs.getString("kind")), rs.getInt("menu_id"),
				rs.getObject("store_id", UUID.class), rs.getString("store_name"),
				rs.getObject("area_id", Integer.class));
	}

	private static String normalizeName(String name) {
		String nfkc = Normalizer.normalize(name, Normalizer.Form.NFKC);
		return INVISIBLE.matcher(nfkc).replaceAll("").toLowerCase(Locale.ROOT);
	}

	/** 관리자와 봇의 요청은 저장하지 않는다. */
	static boolean ignored(boolean admin, String userAgent) {
		return admin || (userAgent != null && BOT.matcher(userAgent).find());
	}

	/** 값이 맞지 않으면 InvalidReportException. 도배로 보는 요청은 조용히 버린다. */
	@Transactional
	public void record(ReportRequest req, boolean admin, String userAgent, String address) {
		if (ignored(admin, userAgent)) {
			return;
		}
		// 보관한 메뉴는 공개 페이지가 남아 있어도 조사 대상이 아니라 제보를 받지 않는다.
		Menu menu = menus.findPublicBySlug(req.menuSlug())
				.filter(m -> m.getStatus() != MenuStatus.ARCHIVED)
				.orElseThrow(InvalidReportException::new);
		Instant now = Instant.now(clock);
		LocalDate today = LocalDate.ofInstant(now, KST);
		if (req.seenOn() != null
				&& (req.seenOn().isAfter(today) || req.seenOn().isBefore(today.minusDays(SEEN_ON_DAYS)))) {
			throw new InvalidReportException();
		}
		UUID storeId = req.storeId();
		String storeName = null;
		Integer areaId = null;
		String storeLink = null;
		if (req.kind() == ReportKind.ENDED || req.kind() == ReportKind.CHANGE) {
			if (storeId == null || !places.sellsPublicly(menu.getId(), storeId)) {
				throw new InvalidReportException();
			}
		}
		else if (storeId != null) {
			if (!places.isPublicStore(storeId)) {
				throw new InvalidReportException();
			}
			if (places.sellsPublicly(menu.getId(), storeId)) {
				return;
			}
		}
		else {
			storeName = blankToNull(req.storeName());
			if (storeName == null || normalizeName(storeName).isEmpty() || req.areaSlug() == null) {
				throw new InvalidReportException();
			}
			areaId = areas.findBySlug(req.areaSlug()).map(Area::getId).orElseThrow(InvalidReportException::new);
			storeLink = blankToNull(req.storeLink());
		}

		// 같은 방문자의 요청이 동시에 와도 중복·한도 검사를 통과하지 못하게 트랜잭션이 끝날 때까지 줄 세운다.
		jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
		}, req.visitorId().toString());
		// 중복과 방문자 한도에 걸린 요청이 주소·전체 한도를 쓰지 않도록 먼저 확인한다.
		if (isDuplicate(req.visitorId(), groupKey(req.kind(), menu.getId(), storeId, storeName, areaId), now)
				|| countSince(req.visitorId(), now.minus(VISITOR_WINDOW)) >= MAX_PER_VISITOR_PER_DAY
				|| !addresses.tryAcquire(address, now, () -> cap.tryAcquire(now))) {
			return;
		}
		jdbc.update("""
				insert into reports(kind, menu_id, store_id, store_name, area_id, store_link, seen_on, evidence_url,
				  purchase_mode, note, visitor_id, created_at, change_field)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""", req.kind().name(), menu.getId(), storeId, storeName, areaId, storeLink, req.seenOn(),
				blankToNull(req.evidenceUrl()), req.purchaseMode() == null ? null : req.purchaseMode().name(),
				blankToNull(req.note()), req.visitorId(), now.atOffset(ZoneOffset.UTC),
				req.changeField() == null ? null : req.changeField().name());
	}

	private boolean isDuplicate(UUID visitorId, String key, Instant now) {
		return jdbc.query("""
				select kind, menu_id, store_id, store_name, area_id from reports
				where visitor_id = ? and created_at > ?
				""", (rs, i) -> groupKey(rs),
				visitorId, now.minus(DUPLICATE_WINDOW).atOffset(ZoneOffset.UTC)).contains(key);
	}

	private int countSince(UUID visitorId, Instant since) {
		return jdbc.queryForObject("select count(*) from reports where visitor_id = ? and created_at > ?",
				Integer.class, visitorId, since.atOffset(ZoneOffset.UTC));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
