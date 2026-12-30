package com.dessertpin.recheck;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 블로그 자동 재확인 설정. dailyLimit은 KST 하루 검색 호출 수 상한이고 0 이하면 끈다. */
@ConfigurationProperties("dessertpin.blog-recheck")
public record BlogRecheckProperties(@DefaultValue("500") int dailyLimit, @DefaultValue("150") long delayMs,
		@DefaultValue("true") boolean scheduleEnabled) {
}
