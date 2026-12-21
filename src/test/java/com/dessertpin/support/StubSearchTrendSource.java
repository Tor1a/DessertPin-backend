package com.dessertpin.support;

import com.dessertpin.trend.DailyRatio;
import com.dessertpin.trend.SearchTrendSource;
import com.dessertpin.trend.TrendSourceException;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

// 모든 통합 테스트가 공유하는 테스트용 검색 추이 출처. 네트워크를 쓰지 않고 호출만 기록한다.
public class StubSearchTrendSource implements SearchTrendSource {

	public record Call(List<String> keywords, LocalDate start, LocalDate end) {
	}

	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private final Map<String, Reason> failingKeywords = new ConcurrentHashMap<>();
	private volatile List<DailyRatio> result = List.of();
	private volatile Reason failure;
	private volatile boolean available = true;
	private volatile Runnable onFetch;

	@Override
	public String key() {
		return "naver-datalab";
	}

	@Override
	public boolean available() {
		return available;
	}

	@Override
	public List<DailyRatio> fetch(List<String> keywords, LocalDate start, LocalDate end) {
		calls.add(new Call(List.copyOf(keywords), start, end));
		Runnable hook = onFetch;
		if (hook != null) {
			onFetch = null; // 한 번만 실행
			hook.run();
		}
		if (!available) {
			throw new TrendSourceException(Reason.UNAVAILABLE, "키 없음(테스트)");
		}
		Reason byKeyword = keywords.stream().map(failingKeywords::get).filter(r -> r != null).findFirst().orElse(null);
		Reason reason = byKeyword != null ? byKeyword : failure;
		if (reason != null) {
			throw new TrendSourceException(reason, "조회 실패(테스트)");
		}
		return result;
	}

	public void willReturn(List<DailyRatio> ratios) {
		this.result = List.copyOf(ratios);
		this.failure = null;
	}

	public void willFail(Reason reason) {
		this.failure = reason;
	}

	/** 검색어에 keyword가 들어 있는 조회만 실패시킨다. */
	public void failFor(String keyword, Reason reason) {
		failingKeywords.put(keyword, reason);
	}

	/** 다음 조회 한 번이 시작될 때 실행할 동작(조회 중 데이터가 바뀌는 경우를 흉내 낸다). */
	public void onFetch(Runnable action) {
		this.onFetch = action;
	}

	public void setAvailable(boolean available) {
		this.available = available;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public void reset() {
		calls.clear();
		failingKeywords.clear();
		result = List.of();
		failure = null;
		available = true;
		onFetch = null;
	}
}
