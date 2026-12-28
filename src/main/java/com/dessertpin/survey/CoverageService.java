package com.dessertpin.survey;

import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.survey.dto.CoverageResponse;
import com.dessertpin.survey.dto.CoverageResponse.AreaCoverage;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 메뉴 하나를 조사 대상 매장에서 어디까지 확인했는지 상권별로 센다. 매장 수와 상관없이 쿼리 한 번이다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CoverageService {

	private static final String NO_AREA_NAME = "상권 미지정";

	private final MenuRepository menus;
	private final JdbcTemplate jdbc;

	public CoverageResponse coverage(int menuId) {
		if (!menus.existsById(menuId)) {
			throw new MenuNotFoundException(menuId);
		}
		// 매장마다 분류는 하나다. 공개 판매는 공개 화면과 같은 뷰(PlaceQueryRepository.sellsPublicly)로 보고,
		// 나머지는 표시 이름 없는 기본 줄과 판단 불가를 뺀 최신 조사 결과로 나눈다.
		return new CoverageResponse(jdbc.query("""
				with states as (
				  select s.id as store_id,
				    case
				      when exists (select 1 from public_store_menus v where v.menu_id = ? and v.store_id = s.id)
				        then 'LISTED'
				      when sm.is_active then 'NOT_PUBLIC'
				      when not sm.is_active and sm.hidden_at is null then 'ENDED'
				      when sm.id is null and (
				             select c.result from menu_checks c
				             where c.store_id = s.id and c.menu_id = ? and c.result <> 'INCONCLUSIVE'
				             order by c.checked_at desc, c.id desc limit 1) = 'NOT_FOUND'
				        then 'NOT_FOUND'
				      else 'UNCHECKED'
				    end as state
				  from stores s
				  left join store_menus sm on sm.store_id = s.id and sm.menu_id = ? and sm.display_name is null
				  where s.store_type = 'INDEPENDENT' and s.status = 'ACTIVE'
				)
				select a.id as area_id, a.name as area_name, count(*) as total,
				       count(*) filter (where st.state = 'UNCHECKED') as unchecked,
				       count(*) filter (where st.state = 'NOT_FOUND') as not_found,
				       count(*) filter (where st.state = 'ENDED') as ended,
				       count(*) filter (where st.state = 'NOT_PUBLIC') as not_public,
				       count(*) filter (where st.state = 'LISTED') as listed
				from states st
				left join store_areas sa on sa.store_id = st.store_id
				left join areas a on a.id = sa.area_id
				group by a.id
				order by a.name collate "C" nulls last, a.slug
				""", (rs, i) -> {
			Integer areaId = rs.getObject("area_id", Integer.class);
			return new AreaCoverage(areaId, areaId == null ? NO_AREA_NAME : rs.getString("area_name"),
					rs.getInt("total"), rs.getInt("unchecked"), rs.getInt("not_found"), rs.getInt("ended"),
					rs.getInt("not_public"), rs.getInt("listed"));
		}, menuId, menuId, menuId));
	}
}
