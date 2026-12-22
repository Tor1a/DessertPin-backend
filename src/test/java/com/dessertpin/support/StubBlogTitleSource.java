package com.dessertpin.support;

import com.dessertpin.discovery.BlogPost;
import com.dessertpin.discovery.BlogTitleSource;
import com.dessertpin.trend.TrendSourceException;
import com.dessertpin.trend.TrendSourceException.Reason;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

// 테스트용 블로그 제목 출처. 네트워크를 쓰지 않는다. 설정하지 않은 질의·쪽은 빈 목록이다.
public class StubBlogTitleSource implements BlogTitleSource {

	private final Map<String, List<BlogPost>> pages = new ConcurrentHashMap<>();
	private final AtomicInteger calls = new AtomicInteger();
	private volatile Reason failure;
	private volatile boolean available = true;
	private volatile Runnable onFetch;

	@Override
	public boolean available() {
		return available;
	}

	@Override
	public List<BlogPost> fetch(String query, int page) {
		calls.incrementAndGet();
		Runnable hook = onFetch;
		if (hook != null) {
			hook.run();
		}
		if (!available) {
			throw new TrendSourceException(Reason.UNAVAILABLE, "키 없음(테스트)");
		}
		if (failure != null) {
			throw new TrendSourceException(failure, "수집 실패(테스트)");
		}
		return pages.getOrDefault(key(query, page), List.of());
	}

	public void willReturn(String query, int page, List<BlogPost> posts) {
		pages.put(key(query, page), List.copyOf(posts));
	}

	public void willFail(Reason reason) {
		this.failure = reason;
	}

	/** fetch가 불릴 때마다 실행할 동작. 실행 중 상태를 붙잡아 두는 테스트용. */
	public void onFetch(Runnable hook) {
		this.onFetch = hook;
	}

	public void setAvailable(boolean available) {
		this.available = available;
	}

	public int calls() {
		return calls.get();
	}

	public void reset() {
		pages.clear();
		calls.set(0);
		failure = null;
		available = true;
		onFetch = null;
	}

	private static String key(String query, int page) {
		return query + "\n" + page;
	}
}
