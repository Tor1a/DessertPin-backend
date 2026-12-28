package com.dessertpin.place.dto;

import java.time.LocalDate;

public record ChainNote(String brandName, String sourceUrl, LocalDate checkedOn) {
}
