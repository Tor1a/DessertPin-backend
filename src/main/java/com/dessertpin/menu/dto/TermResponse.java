package com.dessertpin.menu.dto;

import com.dessertpin.menu.MenuTerm;
import com.dessertpin.menu.TermRelation;

public record TermResponse(Long id, String term, TermRelation relation) {

	public static TermResponse from(MenuTerm t) {
		return new TermResponse(t.getId(), t.getTermNormalized(), t.getRelation());
	}
}
