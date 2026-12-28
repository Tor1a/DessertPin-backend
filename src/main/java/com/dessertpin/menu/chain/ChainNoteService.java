package com.dessertpin.menu.chain;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChainNoteService {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final JdbcTemplate jdbc;
	private final MenuRepository menus;
	private final PublicPaths publicPaths;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	/** 공개 화면과 같은 순서: 최근 확인일, 같으면 브랜드 이름. */
	public List<AdminChainNoteResponse> list(int menuId) {
		return jdbc.query("""
				select id, brand_name, product_name, match_type, checked_on, source_url
				from menu_chain_notes
				where menu_id = ?
				order by checked_on desc, brand_name collate "C"
				""", (rs, i) -> new AdminChainNoteResponse(rs.getLong("id"), rs.getString("brand_name"),
				rs.getString("product_name"), ChainMatchType.valueOf(rs.getString("match_type")),
				rs.getObject("checked_on", LocalDate.class), rs.getString("source_url")), menuId);
	}

	@Transactional
	public AdminChainNoteResponse add(int menuId, ChainNoteRequest request) {
		Menu menu = requireMenu(menuId);
		requireNotFuture(request.checkedOn());
		long id;
		try {
			id = jdbc.queryForObject("""
					insert into menu_chain_notes(menu_id, brand_name, product_name, match_type, checked_on, source_url)
					values (?, ?, ?, ?, ?, ?) returning id
					""", Long.class, menuId, request.brandName(), request.productName(), request.matchType().name(),
					request.checkedOn(), request.sourceUrl());
		} catch (DuplicateKeyException e) {
			throw new DuplicateChainBrandException(request.brandName(), e);
		}
		publishChanged(menu);
		return response(id, request);
	}

	@Transactional
	public AdminChainNoteResponse update(int menuId, long id, ChainNoteRequest request) {
		Menu menu = requireMenu(menuId);
		requireNotFuture(request.checkedOn());
		int updated;
		try {
			updated = jdbc.update("""
					update menu_chain_notes
					set brand_name = ?, product_name = ?, match_type = ?, checked_on = ?, source_url = ?
					where id = ? and menu_id = ?
					""", request.brandName(), request.productName(), request.matchType().name(), request.checkedOn(),
					request.sourceUrl(), id, menuId);
		} catch (DuplicateKeyException e) {
			throw new DuplicateChainBrandException(request.brandName(), e);
		}
		if (updated == 0) {
			throw new ChainNoteNotFoundException(id);
		}
		publishChanged(menu);
		return response(id, request);
	}

	@Transactional
	public void remove(int menuId, long id) {
		Menu menu = requireMenu(menuId);
		if (jdbc.update("delete from menu_chain_notes where id = ? and menu_id = ?", id, menuId) == 0) {
			throw new ChainNoteNotFoundException(id);
		}
		publishChanged(menu);
	}

	private static AdminChainNoteResponse response(long id, ChainNoteRequest request) {
		return new AdminChainNoteResponse(id, request.brandName(), request.productName(), request.matchType(),
				request.checkedOn(), request.sourceUrl());
	}

	private Menu requireMenu(int id) {
		return menus.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
	}

	private void requireNotFuture(LocalDate checkedOn) {
		if (checkedOn.isAfter(LocalDate.ofInstant(clock.instant(), SEOUL))) {
			throw new InvalidChainNoteException("확인일은 오늘 이후일 수 없습니다.");
		}
	}

	private void publishChanged(Menu menu) {
		if (menu.getStatus().hasPublicPage()) {
			events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(List.of(menu))));
		}
	}
}
