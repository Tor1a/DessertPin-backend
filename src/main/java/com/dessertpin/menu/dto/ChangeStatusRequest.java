package com.dessertpin.menu.dto;

import com.dessertpin.menu.MenuStatus;
import jakarta.validation.constraints.NotNull;

public record ChangeStatusRequest(@NotNull MenuStatus status) {
}
