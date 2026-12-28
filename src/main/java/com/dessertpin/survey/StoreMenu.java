package com.dessertpin.survey;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 검수를 거친 판매 관계. 이 조사 흐름은 display_name이 NULL인 기본 행만 다룬다. */
@Entity
@Table(name = "store_menus")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StoreMenu {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "store_id", nullable = false, updatable = false)
	private UUID storeId;

	@Column(name = "menu_id", nullable = false, updatable = false)
	private Integer menuId;

	@Column(name = "display_name")
	private String displayName;

	private Integer price;

	@Column(name = "starts_on")
	private LocalDate startsOn;

	@Column(name = "ends_on")
	private LocalDate endsOn;

	@Enumerated(EnumType.STRING)
	@Column(name = "purchase_mode", nullable = false)
	private PurchaseMode purchaseMode = PurchaseMode.UNKNOWN;

	@Column(name = "sale_note")
	private String saleNote;

	@Enumerated(EnumType.STRING)
	@Column(name = "source_type", nullable = false)
	private SourceType sourceType;

	@Column(name = "source_url")
	private String sourceUrl;

	@Column(name = "source_published_at")
	private Instant sourcePublishedAt;

	@Column(name = "first_seen_on")
	private LocalDate firstSeenOn;

	@Column(name = "last_verified_at")
	private Instant lastVerifiedAt;

	@Column(name = "published_at")
	private Instant publishedAt;

	@Column(name = "first_published_at")
	private Instant firstPublishedAt;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;

	@Column(name = "hidden_at")
	private Instant hiddenAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "hidden_reason")
	private HiddenReason hiddenReason;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public static StoreMenu register(UUID storeId, Integer menuId, SourceType sourceType, String sourceUrl,
			Instant sourcePublishedAt, PurchaseMode purchaseMode, String saleNote, LocalDate today, Instant now) {
		StoreMenu sm = new StoreMenu();
		sm.storeId = storeId;
		sm.menuId = menuId;
		sm.sourceType = sourceType;
		sm.sourceUrl = sourceUrl;
		sm.sourcePublishedAt = sourcePublishedAt;
		sm.purchaseMode = purchaseMode != null ? purchaseMode : PurchaseMode.UNKNOWN;
		sm.saleNote = normalizeNote(saleNote);
		sm.firstSeenOn = today;
		sm.lastVerifiedAt = now;
		sm.publishedAt = now;
		sm.firstPublishedAt = now;
		sm.active = true;
		return sm;
	}

	/** 판매 확인. 확인일을 갱신하고, 근거 미발견으로 내려간 것(STALE)만 다시 올린다. ADMIN은 그대로 둔다. */
	public void verify(Instant now) {
		this.lastVerifiedAt = now;
		if (hiddenReason == HiddenReason.STALE) {
			unhide();
		}
	}

	public void replaceEvidence(SourceType sourceType, String sourceUrl, Instant sourcePublishedAt) {
		this.sourceType = sourceType;
		this.sourceUrl = sourceUrl;
		this.sourcePublishedAt = sourcePublishedAt;
	}

	public void changePurchaseInfo(PurchaseMode purchaseMode, String saleNote) {
		if (purchaseMode != null) {
			this.purchaseMode = purchaseMode;
		}
		if (saleNote != null) {
			this.saleNote = normalizeNote(saleNote);
		}
	}

	/** 앞뒤 공백을 걷어내고, 비어 있으면 없는 값(null)으로 본다. */
	private static String normalizeNote(String note) {
		if (note == null || note.isBlank()) {
			return null;
		}
		return note.strip();
	}

	public void hideStale(Instant now) {
		this.hiddenAt = now;
		this.hiddenReason = HiddenReason.STALE;
	}

	public void hideByAdmin(Instant now) {
		this.hiddenAt = now;
		this.hiddenReason = HiddenReason.ADMIN;
	}

	public void unhide() {
		this.hiddenAt = null;
		this.hiddenReason = null;
	}

	public void end() {
		this.active = false;
	}

	/** 종료했던 판매처를 새 근거와 함께 되살린다. first_seen_on은 그대로 두고, 운영자가 내린(ADMIN) 숨김은 유지한다. */
	public void revive(SourceType sourceType, String sourceUrl, Instant sourcePublishedAt, Instant now) {
		this.active = true;
		this.endsOn = null;
		if (hiddenReason == HiddenReason.STALE) {
			unhide();
		}
		replaceEvidence(sourceType, sourceUrl, sourcePublishedAt);
		this.lastVerifiedAt = now;
		this.publishedAt = now;
	}

	/** 지금 공개 목록에 나올 수 있는 상태(매장·메뉴 조건은 제외). */
	public boolean isListed() {
		return active && hiddenAt == null;
	}
}
