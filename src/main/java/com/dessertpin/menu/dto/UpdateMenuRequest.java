package com.dessertpin.menu.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 보낸 필드만 바꾼다. null이면 그대로 둔다. 빈 소개는 지우고, 재료·식감 목록은 통째로 바꾼다. */
public record UpdateMenuRequest(
		@Size(min = 1, max = 50) String name,
		@Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
		@Size(max = 80) String description,
		@Size(max = 5) List<@NotNull @Size(min = 1, max = 20) String> ingredients,
		@Size(max = 5) List<@NotNull @Size(min = 1, max = 20) String> textures) {

	public UpdateMenuRequest {
		name = name == null ? null : name.strip();
		description = description == null ? null : description.strip();
		ingredients = normalize(ingredients);
		textures = normalize(textures);
	}

	/** 항목의 앞뒤 공백을 지우고 입력 순서대로 중복을 없앤다. null 항목은 검증에서 걸리도록 남긴다. */
	private static List<String> normalize(List<String> items) {
		return items == null ? null : items.stream().map(i -> i == null ? null : i.strip()).distinct().toList();
	}
}
