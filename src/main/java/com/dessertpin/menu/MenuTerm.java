package com.dessertpin.menu;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "menu_terms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuTerm {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "term_normalized", nullable = false)
	private String termNormalized;

	@Column(name = "menu_id", nullable = false)
	private Integer menuId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private TermRelation relation;

	public static MenuTerm of(Integer menuId, String termNormalized, TermRelation relation) {
		MenuTerm term = new MenuTerm();
		term.menuId = menuId;
		term.termNormalized = termNormalized;
		term.relation = relation;
		return term;
	}
}
