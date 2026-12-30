package com.dessertpin.discovery;

import java.time.LocalDate;

public record BlogPost(String link, String title, LocalDate postDate, String description) {
}
