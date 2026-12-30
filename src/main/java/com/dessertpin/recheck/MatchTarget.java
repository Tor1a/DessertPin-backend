package com.dessertpin.recheck;

import java.util.List;
import java.util.Set;

/** 블로그 글과 맞춰 볼 판매 기록 하나. menuTerms는 메뉴 대표 이름과 별칭이다. */
public record MatchTarget(String storeName, List<String> menuTerms, Set<String> townWords) {
}
