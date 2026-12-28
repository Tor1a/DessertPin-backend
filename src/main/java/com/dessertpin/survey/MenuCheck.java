package com.dessertpin.survey;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 조사 기록: 어떤 매장에서 어떤 메뉴를 찾아봤고 결과가 무엇이었나. 쌓기만 한다. */
@Entity
@Table(name = "menu_checks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuCheck {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "check_session_id", nullable = false, updatable = false)
	private UUID checkSessionId;

	@Column(name = "store_id", nullable = false, updatable = false)
	private UUID storeId;

	@Column(name = "menu_id", nullable = false, updatable = false)
	private Integer menuId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private CheckResult result;

	@Column(name = "source_url", updatable = false)
	private String sourceUrl;

	@Column(name = "new_launch", nullable = false, updatable = false)
	private boolean newLaunch;

	@Column(name = "checked_at", nullable = false, updatable = false)
	private Instant checkedAt;

	public static MenuCheck record(UUID sessionId, UUID storeId, Integer menuId, CheckResult result,
			String sourceUrl, boolean newLaunch, Instant now) {
		MenuCheck c = new MenuCheck();
		c.checkSessionId = sessionId;
		c.storeId = storeId;
		c.menuId = menuId;
		c.result = result;
		c.sourceUrl = sourceUrl;
		c.newLaunch = newLaunch;
		c.checkedAt = now;
		return c;
	}
}
