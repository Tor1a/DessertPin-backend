package com.dessertpin.search.dto;

import com.dessertpin.menu.MenuStatus;

public record SearchResult(String slug, String name, MenuStatus status) {
}
