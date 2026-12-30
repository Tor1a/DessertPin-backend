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
import java.time.Duration;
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

	/** 자동으로 내리기까지 필요한 연속 미발견 횟수. */
	private static final int AUTO_MISSES_TO_HIDE = 2;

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

	/** 블로그 자동 재확인이 마지막으로 이 기록을 검색한 시각. */
	@Column(name = "auto_checked_at")
	private Instant autoCheckedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "verified_by")
	private VerifiedBy verifiedBy;

	@Column(name = "auto_miss_count", nullable = false)
	private int autoMissCount;

	@Column(name = "auto_hidden_at")
	private Instant autoHiddenAt;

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

	/** 블로그 글에서 판매를 확인했다. 근거 미발견 숨김(STALE)이 풀렸으면 true. */
	public boolean autoVerify(String url, Instant postPublishedAt, Instant now) {
		boolean wasStale = hiddenReason == HiddenReason.STALE;
		replaceEvidence(SourceType.PUBLIC_POST, url, postPublishedAt);
		verify(now);
		this.verifiedBy = VerifiedBy.AUTO;
		this.autoMissCount = 0;
		this.autoHiddenAt = null;
		this.autoCheckedAt = now;
		return wasStale;
	}

	/** 블로그에서 근거를 찾지 못했다. 확인이 30일 넘게 지났고 두 번 이상 못 찾았으면 내리고 true. */
	public boolean autoMiss(Instant now) {
		this.autoMissCount++;
		this.autoCheckedAt = now;
		Instant oldest = now.minus(Duration.ofDays(ListingPolicy.EVIDENCE_MAX_AGE_DAYS));
		boolean outdated = lastVerifiedAt == null || lastVerifiedAt.isBefore(oldest);
		if (isListed() && outdated && autoMissCount >= AUTO_MISSES_TO_HIDE) {
			hideStale(now);
			this.autoHiddenAt = now;
			return true;
		}
		return false;
	}

	/** 사람이 조사로 확인했다. 자동 재확인이 남긴 미발견 기록을 지운다. */
	public void markManual() {
		this.verifiedBy = VerifiedBy.MANUAL;
		this.autoMissCount = 0;
		this.autoHiddenAt = null;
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
		this.autoHiddenAt = null;
	}

	/** 운영자가 다시 올린다. 쌓인 자동 미발견 횟수도 지워 다음 한 번의 미발견으로 다시 내려가지 않게 한다. */
	public void unhideByAdmin() {
		unhide();
		this.autoMissCount = 0;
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
