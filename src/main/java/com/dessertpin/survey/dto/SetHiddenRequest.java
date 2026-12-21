package com.dessertpin.survey.dto;

import jakarta.validation.constraints.NotNull;

public record SetHiddenRequest(@NotNull Boolean hidden) {
}
