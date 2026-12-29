package com.dessertpin.report;

import com.dessertpin.report.dto.AdminReportsResponse;
import com.dessertpin.report.dto.ReportGroup;
import com.dessertpin.survey.PurchaseMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 검수 화면의 제보 묶음. 묶음 키는 ReportService.groupKey로 읽을 때 계산한다. */
@Service
@RequiredArgsConstructor
public class ReportQueryService {

	private static final int RECENT_LIMIT = 50;

	private final JdbcTemplate jdbc;

	public AdminReportsResponse list() {
		List<ReportGroup> pending = groups("r.status = 'PENDING'").stream()
				.sorted(Comparator.comparing(ReportGroup::lastAt).reversed())
				.toList();
		// 한 번의 처리는 decided_at이 같으므로, 최근 처리 시각 50개만 읽으면 최근 묶음 50개가 모두 들어 있다.
		List<ReportGroup> recent = groups("""
				r.decided_at in (select decided_at from reports where decided_at is not null
				  group by decided_at order by decided_at desc limit %d)
				""".formatted(RECENT_LIMIT)).stream()
				.sorted(Comparator.comparing(ReportGroup::decidedAt).reversed())
				.limit(RECENT_LIMIT)
				.toList();
		return new AdminReportsResponse(pending, recent);
	}

	/** 검수를 기다리는 묶음 수. */
	public int pendingGroupCount() {
		return groups("r.status = 'PENDING'").size();
	}

	/** 방금 함께 처리한 제보들의 묶음. */
	ReportGroup group(Collection<Long> ids) {
		String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
		return groups("r.id in (" + placeholders + ")", ids.toArray()).getFirst();
	}

	private record Row(String key, String storeName, Integer areaId, String areaName, UUID visitorId, String status,
			Instant decidedAt, String decisionReason, UUID linkedStoreId, UUID storeId, ReportKind kind, int menuId,
			String menuName, ReportGroup.Item item) {
	}

	private record GroupId(String key, Instant decidedAt) {
	}

	/** condition은 코드에 적은 SQL만 넘긴다. 묶음 안의 제보는 최신순이고, 묶음의 이름은 가장 최근 제보를 따른다. */
	private List<ReportGroup> groups(String condition, Object... args) {
		List<Row> rows = jdbc.query("""
				select r.id, r.kind, r.menu_id, m.name as menu_name, r.store_id,
				       coalesce(s.name, r.store_name) as store_name, r.area_id, a.name as area_name, r.store_link,
				       r.seen_on, r.evidence_url, r.purchase_mode, r.note, r.visitor_id, r.created_at, r.status,
				       r.decided_at, r.decision_reason, r.linked_store_id, r.change_field
				from reports r
				join menus m on m.id = r.menu_id
				left join stores s on s.id = r.store_id
				left join areas a on a.id = r.area_id
				where %s
				order by r.created_at desc, r.id desc
				""".formatted(condition), ReportQueryService::row, args);
		return rows.stream()
				.collect(Collectors.groupingBy(
						row -> new GroupId(row.key(), row.decidedAt()),
						LinkedHashMap::new, Collectors.toList()))
				.entrySet().stream()
				.map(entry -> toGroup(entry.getKey(), entry.getValue()))
				.toList();
	}

	private static ReportGroup toGroup(GroupId id, List<Row> rows) {
		Row latest = rows.getFirst();
		return new ReportGroup(id.key(), latest.kind(), latest.menuId(), latest.menuName(), latest.storeId(),
				latest.storeName(), latest.areaId(), latest.areaName(),
				(int) rows.stream().map(Row::visitorId).distinct().count(), rows.size(),
				rows.getLast().item().createdAt(), latest.item().createdAt(), latest.status(), id.decidedAt(),
				latest.decisionReason(), latest.linkedStoreId(), rows.stream().map(Row::item).toList());
	}

	private static Row row(ResultSet rs, int i) throws SQLException {
		String purchaseMode = rs.getString("purchase_mode");
		String changeField = rs.getString("change_field");
		ReportGroup.Item item = new ReportGroup.Item(rs.getLong("id"), rs.getObject("seen_on", LocalDate.class),
				rs.getString("evidence_url"), rs.getString("store_link"),
				purchaseMode == null ? null : PurchaseMode.valueOf(purchaseMode), rs.getString("note"),
				instant(rs, "created_at"), changeField == null ? null : ChangeField.valueOf(changeField));
		return new Row(ReportService.groupKey(rs), rs.getString("store_name"),
				rs.getObject("area_id", Integer.class), rs.getString("area_name"),
				rs.getObject("visitor_id", UUID.class), rs.getString("status"), instant(rs, "decided_at"),
				rs.getString("decision_reason"), rs.getObject("linked_store_id", UUID.class),
				rs.getObject("store_id", UUID.class), ReportKind.valueOf(rs.getString("kind")), rs.getInt("menu_id"),
				rs.getString("menu_name"), item);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}
}
