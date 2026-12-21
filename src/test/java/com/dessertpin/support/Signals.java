package com.dessertpin.support;

import org.springframework.jdbc.core.JdbcTemplate;

/** 후보 메뉴를 유행으로 올리기 전에 승격 조건(서로 다른 신호 2종)을 채워 두는 준비 코드. */
public final class Signals {

	private Signals() {
	}

	public static void qualify(JdbcTemplate jdbc, int menuId) {
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'EXTERNAL_DEMAND', now())",
				menuId);
		jdbc.update("insert into menu_signals (menu_id, signal_type, observed_at) values (?, 'INTERNAL_DEMAND', now())",
				menuId);
	}
}
