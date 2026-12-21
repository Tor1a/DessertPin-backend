package com.dessertpin.menu.dto;

import com.dessertpin.menu.TermRelation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTermRequest(@NotBlank @Size(max = 50) String term, @NotNull TermRelation relation) {
}
