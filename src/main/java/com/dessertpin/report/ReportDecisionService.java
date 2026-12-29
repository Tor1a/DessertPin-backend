package com.dessertpin.report;

import com.dessertpin.report.dto.ReportDecisionRequest;
import com.dessertpin.report.dto.ReportGroup;
import com.dessertpin.store.StoreNotFoundException;
import com.dessertpin.store.StoreRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 검수 처리. 공개 상태·판매 관계·신호는 바꾸지 않고, 승인하면 조사 재확인 대상만 남긴다. */
@Service
@RequiredArgsConstructor
public class ReportDecisionService {

	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final StoreRepository stores;
	private final ReportQueryService query;

	private record Pending(long id, String key, ReportKind kind, int menuId, UUID storeId) {
	}

	/** 지금 대기 중인 같은 키의 제보를 모두 처리한다. 이후에 온 제보는 새 묶음이 된다. */
	@Transactional
	public ReportGroup decide(ReportDecisionRequest request) {
		boolean accept = request.action() == ReportDecisionRequest.Action.ACCEPT;
		if (!accept && (request.reason() == null || request.reason().isEmpty())) {
			throw ReportDecisionException.reasonRequired();
		}
		// 동시에 처리하면 뒤의 요청은 여기서 기다렸다가, 처리된 행이 빠져 409가 된다.
		List<Pending> pending = jdbc.query("""
				select id, kind, menu_id, store_id, store_name, area_id from reports
				where status = 'PENDING' order by id for update
				""", (rs, i) -> {
			ReportKind kind = ReportKind.valueOf(rs.getString("kind"));
			int menuId = rs.getInt("menu_id");
			UUID storeId = rs.getObject("store_id", UUID.class);
			return new Pending(rs.getLong("id"), ReportService.groupKey(kind, menuId, storeId,
					rs.getString("store_name"), rs.getObject("area_id", Integer.class)), kind, menuId, storeId);
		}).stream().filter(report -> report.key().equals(request.key())).toList();
		if (pending.isEmpty()) {
			throw ReportDecisionException.alreadyDecided();
		}

		Pending target = pending.getFirst();
		UUID linkedStoreId = accept ? targetStore(target, request) : null;
		Instant now = Instant.now(clock);
		for (Pending report : pending) {
			jdbc.update("""
					update reports set status = ?, decided_at = ?, decision_reason = ?, linked_store_id = ?
					where id = ?
					""", accept ? "ACCEPTED" : "REJECTED", now.atOffset(ZoneOffset.UTC),
					accept ? null : request.reason(), linkedStoreId, report.id());
		}
		if (accept) {
			jdbc.update("""
					insert into store_rechecks(store_id, menu_id, requested_at, source_kind) values (?, ?, ?, ?)
					on conflict (store_id, menu_id)
					do update set requested_at = excluded.requested_at, source_kind = excluded.source_kind
					""", linkedStoreId, target.menuId(), now.atOffset(ZoneOffset.UTC), target.kind().name());
		}
		return query.group(pending.stream().map(Pending::id).toList());
	}

	/** 제보에 매장이 있으면 그 매장, 없으면 관리자가 고른 매장. */
	private UUID targetStore(Pending report, ReportDecisionRequest request) {
		if (report.storeId() != null) {
			return report.storeId();
		}
		if (request.storeId() == null) {
			throw ReportDecisionException.storeRequired();
		}
		if (!stores.existsById(request.storeId())) {
			throw new StoreNotFoundException(request.storeId());
		}
		return request.storeId();
	}
}
