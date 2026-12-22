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
	private final List<List<String>> batches = new CopyOnWriteArrayList<>();
	private final Map<String, Boolean> extra = new java.util.concurrent.ConcurrentHashMap<>();
	private final Map<Integer, ClassifierException.Kind> failOnCalls = new java.util.concurrent.ConcurrentHashMap<>();
	private volatile ClassifierException.Kind failing;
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
		batches.add(List.copyOf(terms));
		int call = batches.size();
		if (!available) {
			throw new ClassifierException("분류 실패(테스트)", ClassifierException.Kind.TRANSPORT);
		}
		ClassifierException.Kind kind = failOnCalls.getOrDefault(call, failing);
		if (kind != null) {
			throw new ClassifierException("분류 실패(테스트)", kind);
		}
		Map<String, Boolean> result = new LinkedHashMap<>();
		for (String term : terms) {
			if (!omitted.contains(term)) {
				result.put(term, menus.contains(term));
			}
		}
		result.putAll(extra);
		return result;
	}

	public void menu(String... terms) {
		menus.addAll(List.of(terms));
	}

	public void omit(String... terms) {
		omitted.addAll(List.of(terms));
	}

	public void willFail() {
		willFail(ClassifierException.Kind.TRANSPORT);
	}

	public void willFail(ClassifierException.Kind kind) {
		this.failing = kind;
	}

	/** n번째(1부터) classify 호출만 실패시킨다. */
	public void failOnCall(int n, ClassifierException.Kind kind) {
		failOnCalls.put(n, kind);
	}

	/** 보내지 않은 단어의 답도 항상 함께 돌려준다. */
	public void alsoAnswer(String term, boolean menu) {
		extra.put(term, menu);
	}

	public List<List<String>> batches() {
		return List.copyOf(batches);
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
		batches.clear();
		extra.clear();
		failOnCalls.clear();
		failing = null;
		available = true;
	}
}
