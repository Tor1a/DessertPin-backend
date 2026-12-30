package com.dessertpin.survey;

import com.dessertpin.menu.Menu;
import com.dessertpin.store.Store;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 조사 표를 만드는 읽기 전용 쿼리. 매장 수와 상관없이 쿼리 수가 일정하도록 한꺼번에 가져온다. */
public interface SurveyQueryRepository extends Repository<MenuCheck, Long> {

	@Query("""
		select m from Menu m
		where m.status <> com.dessertpin.menu.MenuStatus.ARCHIVED
		order by m.id
		""")
	List<Menu> findSurveyMenus();

	@Query("""
		select s from Store s
		where s.storeType in (com.dessertpin.store.StoreType.INDEPENDENT, com.dessertpin.store.StoreType.CHAIN)
		  and s.status = com.dessertpin.store.StoreStatus.ACTIVE
		order by s.createdAt, s.id
		""")
	List<Store> findSurveyableStores();

	@Query("""
		select s from Store s
		where s.storeType in (com.dessertpin.store.StoreType.INDEPENDENT, com.dessertpin.store.StoreType.CHAIN)
		  and s.status = com.dessertpin.store.StoreStatus.ACTIVE
		  and exists (select 1 from s.areas a where a.id = :areaId)
		order by s.createdAt, s.id
		""")
	List<Store> findSurveyableStoresInArea(@Param("areaId") int areaId);

	@Query("""
		select sm from StoreMenu sm
		where sm.storeId in :storeIds and sm.displayName is null
		order by sm.menuId
		""")
	List<StoreMenu> findDefaultListings(@Param("storeIds") Collection<UUID> storeIds);

	/**
	 * 유행 메뉴의 판매 기록이 since 이후 자동으로 숨겨졌고, 그 뒤로 사람이 조사하지 않은 매장. 판매 종료나 운영자 숨김으로
	 * 바뀐 기록에 남은 auto_hidden_at은 세지 않는다.
	 */
	@Query(value = """
		select distinct sm.store_id
		from store_menus sm
		join menus m on m.id = sm.menu_id
		join stores s on s.id = sm.store_id
		where sm.is_active and sm.hidden_reason = 'STALE' and sm.auto_hidden_at >= :since
		  and m.status = 'TRENDING'
		  and (greatest(s.last_checked_at, s.last_partial_checked_at) is null
		    or greatest(s.last_checked_at, s.last_partial_checked_at) < sm.auto_hidden_at)
		""", nativeQuery = true)
	List<UUID> findAutoHiddenTodoStoreIds(@Param("since") Instant since);

	/** 매장·메뉴별로 가장 최근 조사 한 건씩. */
	@Query(value = """
		select distinct on (store_id, menu_id)
		       store_id as storeId, menu_id as menuId, result as result, checked_at as checkedAt
		from menu_checks
		where store_id in (:storeIds)
		order by store_id, menu_id, checked_at desc, id desc
		""", nativeQuery = true)
	List<LatestCheckRow> findLatestChecks(@Param("storeIds") Collection<UUID> storeIds);

	interface LatestCheckRow {
		UUID getStoreId();

		Integer getMenuId();

		String getResult();

		Instant getCheckedAt();
	}
}
