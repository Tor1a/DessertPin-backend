package com.dessertpin.discovery.dto;

import jakarta.validation.constraints.NotNull;

public record MergeDiscoveryRequest(@NotNull Integer menuId) {
}
