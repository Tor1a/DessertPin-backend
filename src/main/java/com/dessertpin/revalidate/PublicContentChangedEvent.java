package com.dessertpin.revalidate;

import java.util.List;

/** 재생성할 경로 목록. 경로 계산은 PublicPaths가 맡는다. */
public record PublicContentChangedEvent(List<String> paths) {
}
