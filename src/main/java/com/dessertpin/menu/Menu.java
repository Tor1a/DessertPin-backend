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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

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

	public void rename(String name) {
		this.name = name;
	}

	public void changeSlug(String slug) {
		this.slug = slug;
	}
}
