package com.dessertpin.trend;

import java.time.LocalDate;
import java.util.List;

/** 외부 검색 추이 출처. 구현은 출처마다 하나씩 둔다. */
public interface SearchTrendSource {

	/** 출처 키. 신호의 source_key로 쓴다. */
	String key();

	/** 조회에 필요한 설정(키)이 모두 있을 때 true. */
	boolean available();

	/** start~end(포함)의 날짜별 값. 응답에 있는 날만 담는다. 날짜 오름차순. */
	List<DailyRatio> fetch(List<String> keywords, LocalDate start, LocalDate end);
}
