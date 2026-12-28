package com.dessertpin.place.dto;

import java.time.LocalDate;

/** latestFirstSeenOn은 그 상권 매장들의 최초 확인일 중 가장 최근이고, 모두 없으면 null이다. */
public record AreaCount(String slug, String name, int storeCount, LocalDate latestFirstSeenOn) {
}
