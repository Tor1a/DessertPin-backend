package com.dessertpin.survey;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 승인된 제보의 재확인 대상(store_rechecks). 조사 화면과 대시보드가 함께 쓴다. */
@Repository
@RequiredArgsConstructor
public class StoreRecheckRepository {

	private final JdbcTemplate jdbc;

	public record Recheck(UUID storeId, String storeName, int menuId, String menuName, String kind,
			Instant requestedAt) {
	}

	/** 오래된 순. 조사할 수 없는 매장이나 보관한 메뉴는 조사 화면에서 지울 수 없으므로 뺀다. */
	public List<Recheck> findOpen() {
		return jdbc.query("""
				select r.store_id, s.name as store_name, r.menu_id, m.name as menu_name, r.source_kind, r.requested_at
				from store_rechecks r
				join stores s on s.id = r.store_id
				join menus m on m.id = r.menu_id
				where s.store_type in ('INDEPENDENT', 'CHAIN') and s.status = 'ACTIVE' and m.status <> 'ARCHIVED'
				order by r.requested_at, s.name, r.store_id, r.menu_id
				""", (rs, i) -> new Recheck(rs.getObject("store_id", UUID.class), rs.getString("store_name"),
				rs.getInt("menu_id"), rs.getString("menu_name"), rs.getString("source_kind"),
				rs.getObject("requested_at", OffsetDateTime.class).toInstant()));
	}

	void clear(UUID storeId, Collection<Integer> menuIds) {
		jdbc.batchUpdate("delete from store_rechecks where store_id = ? and menu_id = ?",
				menuIds.stream().map(menuId -> new Object[] { storeId, menuId }).toList());
	}
}
