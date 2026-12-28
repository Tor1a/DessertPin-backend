package com.dessertpin.menu;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "menus")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Menu {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(nullable = false, unique = true)
	private String slug;

	@Column(nullable = false, unique = true)
	private String name;

	@Column(name = "is_seasonal", nullable = false)
	private boolean seasonal = false;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private MenuStatus status;

	@Column(name = "detected_at")
	private Instant detectedAt;

	@Column(name = "trending_at")
	private Instant trendingAt;

	@Column(name = "first_published_at")
	private Instant firstPublishedAt;

	@Column(name = "first_signal_at")
	private Instant firstSignalAt;

	@Column(name = "status_changed_at", nullable = false)
	private Instant statusChangedAt;

	private String description;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false, columnDefinition = "text[]")
	private List<String> ingredients = new ArrayList<>();

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false, columnDefinition = "text[]")
	private List<String> textures = new ArrayList<>();

	public static Menu create(String name, String slug, Instant now) {
		Menu menu = new Menu();
		menu.name = name;
		menu.slug = slug;
		menu.status = MenuStatus.CANDIDATE;
		menu.detectedAt = now;
		menu.statusChangedAt = now;
		return menu;
	}

	public void changeStatus(MenuStatus next, Instant now) {
		if (!status.canTransitionTo(next)) {
			throw new InvalidStatusTransitionException(status, next);
		}
		this.status = next;
		this.statusChangedAt = now;
		if (firstPublishedAt == null && next.hasPublicPage()) {
			firstPublishedAt = now;
		}
		if (next == MenuStatus.TRENDING) {
			this.trendingAt = now;
		}
	}

	public void changeFirstSignalAt(Instant firstSignalAt) {
		this.firstSignalAt = firstSignalAt;
	}

	/** null인 인자는 그대로 두고, 빈 소개는 지운다. 바뀐 것이 있으면 true. */
	public boolean changeIntro(String description, List<String> ingredients, List<String> textures) {
		boolean changed = false;
		if (description != null) {
			String next = description.isEmpty() ? null : description;
			changed = !Objects.equals(this.description, next);
			this.description = next;
		}
		if (ingredients != null && !ingredients.equals(this.ingredients)) {
			this.ingredients = new ArrayList<>(ingredients);
			changed = true;
		}
		if (textures != null && !textures.equals(this.textures)) {
			this.textures = new ArrayList<>(textures);
			changed = true;
		}
		return changed;
	}

	public void rename(String name) {
		this.name = name;
	}

	public void changeSlug(String slug) {
		this.slug = slug;
	}
}
