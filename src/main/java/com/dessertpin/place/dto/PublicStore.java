package com.dessertpin.place.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PublicStore(UUID storeId, String name, String address, double lat, double lng, String instagramHandle,
		String orderUrl, List<AreaRef> areas, Instant lastVerifiedAt, LocalDate firstSeenOn, Instant publishedAt,
		Integer distanceMeters, List<Offering> offerings) {
}
