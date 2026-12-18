package com.dessertpin.revalidate;

import java.util.List;

public record PublicContentChangedEvent(List<String> paths) {
}
