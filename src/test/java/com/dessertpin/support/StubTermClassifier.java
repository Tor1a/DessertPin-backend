package com.dessertpin.support;

import com.dessertpin.discovery.ClassifierException;
import com.dessertpin.discovery.TermClassifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;

// 테스트용 분류기. menu()로 지정한 단어만 true, 나머지는 false로 답한다. omit()한 단어는 답에서 뺀다.
public class StubTermClassifier implements TermClassifier {

	private final Set<String> menus = new CopyOnWriteArraySet<>();
	private final Set<String> omitted = new CopyOnWriteArraySet<>();
	private final List<String> received = new CopyOnWriteArrayList<>();
	private volatile boolean failing;
	private volatile boolean available = true;

	@Override
	public boolean available() {
		return available;
	}

	@Override
	public String name() {
		return "stub";
	}

	@Override
	public Map<String, Boolean> classify(List<String> terms) {
		received.addAll(terms);
		if (!available || failing) {
			throw new ClassifierException("분류 실패(테스트)");
		}
		Map<String, Boolean> result = new LinkedHashMap<>();
		for (String term : terms) {
			if (!omitted.contains(term)) {
				result.put(term, menus.contains(term));
			}
		}
		return result;
	}

	public void menu(String... terms) {
		menus.addAll(List.of(terms));
	}

	public void omit(String... terms) {
		omitted.addAll(List.of(terms));
	}

	public void willFail() {
		this.failing = true;
	}

	public void setAvailable(boolean available) {
		this.available = available;
	}

	public List<String> received() {
		return List.copyOf(received);
	}

	public void reset() {
		menus.clear();
		omitted.clear();
		received.clear();
		failing = false;
		available = true;
	}
}
