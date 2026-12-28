package com.dessertpin.search.dto;

/** 검색어와 겹치는 비공개 후보. kind가 MENU면 id는 메뉴 id, DISCOVERY면 발견 단어 id다. */
public record CandidateMatch(String kind, long id, String name) {
}
