package com.dessertpin.support;

import com.dessertpin.revalidate.PageRevalidator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// 모든 통합 테스트가 공유하는 테스트용 PageRevalidator. 네트워크를 쓰지 않고 호출만 기록한다.
public class RecordingPageRevalidator implements PageRevalidator {

	private final List<List<String>> calls = new CopyOnWriteArrayList<>();
	private volatile boolean failing;

	@Override
	public void revalidate(List<String> paths) {
		calls.add(List.copyOf(paths));
		if (failing) {
			throw new IllegalStateException("재생성 호출 실패(테스트)");
		}
	}

	public List<List<String>> calls() {
		return List.copyOf(calls);
	}

	public void failOnCall(boolean failing) {
		this.failing = failing;
	}

	public void reset() {
		calls.clear();
		failing = false;
	}
}
