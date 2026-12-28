package com.dessertpin.menu;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "menu_status_changes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuStatusChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "menu_id", nullable = false)
	private Integer menuId;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", nullable = false)
	private MenuStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", nullable = false)
	private MenuStatus toStatus;

	@Column(name = "public_reason")
	private String publicReason;

	@Column(name = "changed_at", nullable = false)
	private Instant changedAt;

	public static MenuStatusChange of(Integer menuId, MenuStatus from, MenuStatus to, String publicReason,
			Instant changedAt) {
		MenuStatusChange change = new MenuStatusChange();
		change.menuId = menuId;
		change.fromStatus = from;
		change.toStatus = to;
		change.publicReason = publicReason;
		change.changedAt = changedAt;
		return change;
	}

	public void changePublicReason(String publicReason) {
		this.publicReason = publicReason;
	}
}
