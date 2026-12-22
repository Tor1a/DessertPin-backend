package com.dessertpin.place;

import com.dessertpin.place.dto.AreaRef;
import com.dessertpin.place.dto.ChainNote;
import com.dessertpin.survey.PurchaseMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// 공개 대상은 public_store_menus 뷰에서만 고른다. 뷰에 없는 열만 원본 테이블에서 가져온다.
@Repository
@RequiredArgsConstructor
public class PlaceQueryRepository {

	private final JdbcTemplate jdbc;

	List<OfferingRow> findPublicOfferings(int menuId) {
		return jdbc.query("""
				select v.store_id, s.name, s.address, s.lat, s.lng, s.instagram_handle,
				       sm.display_name, sm.price, v.purchase_mode, v.sale_note, v.source_url,
				       v.first_seen_on, v.last_verified_at, v.published_at
				from public_store_menus v
				join store_menus sm on sm.id = v.store_menu_id
				join stores s on s.id = v.store_id
				where v.menu_id = ?
				""", (rs, i) -> new OfferingRow(rs.getObject("store_id", UUID.class), rs.getString("name"),
				rs.getString("address"), rs.getDouble("lat"), rs.getDouble("lng"), rs.getString("instagram_handle"),
				rs.getString("display_name"), rs.getObject("price", Integer.class),
				PurchaseMode.valueOf(rs.getString("purchase_mode")), rs.getString("sale_note"),
				rs.getString("source_url"), rs.getObject("first_seen_on", LocalDate.class),
				instant(rs, "last_verified_at"), instant(rs, "published_at")), menuId);
	}

	/** 매장별 상권. 상권 이름순, 같으면 slug순. 상권이 없는 매장은 맵에 없다. */
	public Map<UUID, List<AreaRef>> findAreasOfStores(Collection<UUID> storeIds) {
		Map<UUID, List<AreaRef>> areas = new HashMap<>();
		if (storeIds.isEmpty()) {
			return areas;
		}
		String placeholders = String.join(",", Collections.nCopies(storeIds.size(), "?"));
		jdbc.query("""
				select sa.store_id, a.slug, a.name
				from store_areas sa
				join areas a on a.id = sa.area_id
				where sa.store_id in (%s)
				order by a.name, a.slug
				""".formatted(placeholders), rs -> {
			areas.computeIfAbsent(rs.getObject("store_id", UUID.class), id -> new ArrayList<>())
					.add(new AreaRef(rs.getString("slug"), rs.getString("name")));
		}, storeIds.toArray());
		return areas;
	}

	public List<ChainNote> findChainNotes(int menuId) {
		return jdbc.query("""
				select brand_name, source_url, checked_on
				from menu_chain_notes
				where menu_id = ?
				order by checked_on desc, brand_name
				""", (rs, i) -> new ChainNote(rs.getString("brand_name"), rs.getString("source_url"),
				rs.getObject("checked_on", LocalDate.class)), menuId);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		return rs.getObject(column, OffsetDateTime.class).toInstant();
	}
}
