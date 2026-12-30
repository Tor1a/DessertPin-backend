package com.dessertpin.place.dto;

/** 공개 상권 목록의 한 줄. region은 상권에 속한 매장 주소로 정한 지역(서울, 경기 등)이다. */
public record PublicArea(String slug, String name, String region) {
}
