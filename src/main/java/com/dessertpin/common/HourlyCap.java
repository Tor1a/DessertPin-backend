package com.dessertpin.common;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** 정시 단위 시간대마다 limit번까지만 허용한다. 서버 한 대의 메모리에서 센다. */
public class HourlyCap {

	private final int limit;
	private Instant hour;
	private int used;

	public HourlyCap(int limit) {
		this.limit = limit;
	}

	public synchronized boolean tryAcquire(Instant now) {
		Instant current = now.truncatedTo(ChronoUnit.HOURS);
		if (!current.equals(hour)) {
			hour = current;
			used = 0;
		}
		if (used >= limit) {
			return false;
		}
		used++;
		return true;
	}
}
