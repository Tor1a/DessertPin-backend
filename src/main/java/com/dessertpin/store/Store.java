package com.dessertpin.store;

import com.dessertpin.area.Area;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 바뀐 컬럼만 UPDATE한다. 동시에 저장해도 읽어 둔 옛 값으로 다른 컬럼(조사 시각 등)을 덮어쓰지 않는다. */
@Entity
@DynamicUpdate
@Table(name = "stores")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Store {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String address;

	@Column(nullable = false)
	private double lat;

	@Column(nullable = false)
	private double lng;

	@Column(name = "instagram_handle")
	private String instagramHandle;

	@Column(name = "order_url")
	private String orderUrl;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private StoreStatus status = StoreStatus.ACTIVE;

	@Enumerated(EnumType.STRING)
	@Column(name = "store_type", nullable = false)
	private StoreType storeType = StoreType.UNKNOWN;

	@Enumerated(EnumType.STRING)
	@Column(name = "check_tier", nullable = false)
	private CheckTier checkTier = CheckTier.WEEKLY;

	@Column(name = "last_checked_at")
	private Instant lastCheckedAt;

	/** 일부 메뉴만 확인한 마지막 시각. 조사 기한에는 쓰지 않는다. */
	@Column(name = "last_partial_checked_at")
	private Instant lastPartialCheckedAt;

	@Column(name = "is_published", nullable = false)
	private boolean published = false;

	@Column(name = "first_published_at")
	private Instant firstPublishedAt;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(name = "store_areas", joinColumns = @JoinColumn(name = "store_id"),
			inverseJoinColumns = @JoinColumn(name = "area_id"))
	private Set<Area> areas = new HashSet<>();

	public static Store create(String name, String address, double lat, double lng, String instagramHandle,
			String orderUrl, Set<Area> areas) {
		Store store = new Store();
		store.name = name;
		store.address = address;
		store.lat = lat;
		store.lng = lng;
		store.instagramHandle = instagramHandle;
		store.orderUrl = orderUrl;
		store.areas = new HashSet<>(areas);
		return store;
	}

	public void rename(String name) {
		this.name = name;
	}

	public void changeAddress(String address) {
		this.address = address;
	}

	public void moveTo(double lat, double lng) {
		this.lat = lat;
		this.lng = lng;
	}

	public void changeInstagramHandle(String instagramHandle) {
		this.instagramHandle = instagramHandle;
	}

	public void changeOrderUrl(String orderUrl) {
		this.orderUrl = orderUrl;
	}

	public void changeStoreType(StoreType storeType) {
		this.storeType = storeType;
	}

	public void changeCheckTier(CheckTier checkTier) {
		this.checkTier = checkTier;
	}

	public void changeStatus(StoreStatus status) {
		this.status = status;
	}

	/** 처음 공개한 시각은 한 번만 남기고 이후에는 지우거나 덮어쓰지 않는다. */
	public void changePublished(boolean published, Instant now) {
		this.published = published;
		if (published && firstPublishedAt == null) {
			firstPublishedAt = now;
		}
	}

	public boolean isEverPublished() {
		return firstPublishedAt != null;
	}

	public void replaceAreas(Set<Area> areas) {
		this.areas.clear();
		this.areas.addAll(areas);
	}

	public void markChecked(Instant now) {
		this.lastCheckedAt = now;
	}

	public void markPartiallyChecked(Instant now) {
		this.lastPartialCheckedAt = now;
	}

	/** 조사 대상: 개인 매장이고 영업 중. */
	public boolean isSurveyable() {
		return storeType == StoreType.INDEPENDENT && status == StoreStatus.ACTIVE;
	}
}
