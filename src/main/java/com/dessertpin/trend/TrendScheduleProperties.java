package com.dessertpin.trend;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** scheduleEnabled가 false면 예약 시각이 되어도 실행하지 않는다. pauseMillis는 메뉴 사이 대기(ms). */
@ConfigurationProperties("dessertpin.trend")
public record TrendScheduleProperties(@DefaultValue("true") boolean scheduleEnabled,
		@DefaultValue("200") long pauseMillis) {
}
