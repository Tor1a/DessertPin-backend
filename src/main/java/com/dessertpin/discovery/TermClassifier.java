package com.dessertpin.discovery;

import java.util.List;
import java.util.Map;

public interface TermClassifier {

	boolean available();

	String name();

	/** 보낸 단어 중 답을 받은 것만 담아 돌려준다. 연결·응답 실패는 ClassifierException. */
	Map<String, Boolean> classify(List<String> terms);
}
