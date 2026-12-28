package com.dessertpin.place.dto;

import java.util.List;

public record MenuPlacesResponse(List<AreaCount> areas, List<PublicStore> stores, List<ChainNote> chainNotes) {
}
