package com.dessertpin.menu;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuTermService {

	private final MenuTermRepository terms;
	private final MenuRepository menus;

	public List<MenuTerm> list(Integer menuId) {
		requireMenu(menuId);
		return terms.findAllByMenuIdOrderByIdAsc(menuId);
	}

	@Transactional
	public MenuTerm add(Integer menuId, String raw, TermRelation relation) {
		Menu menu = requireMenu(menuId);
		String normalized = normalize(raw);
		if (relation == TermRelation.ALIAS) {
			terms.findByTermNormalizedAndRelation(normalized, TermRelation.ALIAS).ifPresent(existing -> {
				throw conflict(existing.getMenuId(), menu, normalized);
			});
		}
		if (terms.existsByMenuIdAndTermNormalizedAndRelation(menuId, normalized, relation)) {
			throw new DuplicateTermException("이미 등록된 표기입니다: " + normalized);
		}
		try {
			return terms.saveAndFlush(MenuTerm.of(menuId, normalized, relation));
		} catch (DataIntegrityViolationException e) {
			throw new DuplicateTermException("이미 등록된 표기입니다: " + normalized, e);
		}
	}

	@Transactional
	public void remove(Integer menuId, Long termId) {
		Menu menu = requireMenu(menuId);
		MenuTerm term = terms.findByIdAndMenuId(termId, menuId).orElseThrow(() -> new TermNotFoundException(termId));
		if (term.getRelation() == TermRelation.ALIAS && term.getTermNormalized().equals(normalize(menu.getName()))) {
			throw new TermIsMenuNameException("대표명의 표기는 지울 수 없습니다: " + term.getTermNormalized());
		}
		terms.delete(term);
	}

	/** 메뉴 등록·이름 변경에서 쓴다. 대표명의 정규화 값을 이 메뉴의 ALIAS로 보장한다. */
	DuplicateTermException conflict(Integer ownerMenuId, Menu self, String normalized) {
		if (self != null && ownerMenuId.equals(self.getId())) {
			return new DuplicateTermException("이미 등록된 표기입니다: " + normalized);
		}
		String ownerName = menus.findById(ownerMenuId).map(Menu::getName).orElse("다른 메뉴");
		return new DuplicateTermException("이미 '" + ownerName + "'의 표기입니다: " + normalized);
	}

	public static String normalize(String raw) {
		try {
			return TermNormalizer.normalize(raw);
		} catch (IllegalArgumentException e) {
			throw new InvalidTermException("표기가 비어 있습니다.");
		}
	}

	private Menu requireMenu(Integer id) {
		return menus.findById(id).orElseThrow(() -> new MenuNotFoundException(id));
	}
}
