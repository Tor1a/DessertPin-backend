package com.dessertpin.menu;

import static com.dessertpin.menu.MenuStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class MenuStatusTest {

	private record Edge(MenuStatus from, MenuStatus to) {
	}

	private static final Set<Edge> ALLOWED = Set.of(
		new Edge(CANDIDATE, TRENDING),
		new Edge(TRENDING, STEADY),
		new Edge(TRENDING, FADING),
		new Edge(STEADY, FADING),
		new Edge(FADING, ARCHIVED),
		new Edge(FADING, TRENDING),
		new Edge(ARCHIVED, TRENDING));

	@Test
	void 모든_조합에서_허용_전이만_true다() {
		for (MenuStatus from : values()) {
			for (MenuStatus to : values()) {
				assertThat(from.canTransitionTo(to))
					.as("%s -> %s", from, to)
					.isEqualTo(ALLOWED.contains(new Edge(from, to)));
			}
		}
	}

	@Test
	void 공개_목록과_공개_페이지_여부() {
		assertThat(CANDIDATE.isPublicListed()).isFalse();
		assertThat(ARCHIVED.isPublicListed()).isFalse();
		assertThat(TRENDING.isPublicListed()).isTrue();
		assertThat(STEADY.isPublicListed()).isTrue();
		assertThat(FADING.isPublicListed()).isTrue();
		assertThat(CANDIDATE.hasPublicPage()).isFalse();
		for (MenuStatus s : new MenuStatus[] {TRENDING, STEADY, FADING, ARCHIVED}) {
			assertThat(s.hasPublicPage()).as(s.name()).isTrue();
		}
	}
}
