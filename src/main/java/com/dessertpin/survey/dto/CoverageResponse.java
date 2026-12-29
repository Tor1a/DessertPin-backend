package com.dessertpin.survey.dto;

import java.util.List;

/** 메뉴 하나의 상권별 조사 범위. total은 나머지 다섯 분류의 합이다. */
public record CoverageResponse(List<AreaCoverage> areas) {

	/** areaId가 null이면 상권이 없는 매장 묶음이다. */
	public record AreaCoverage(Integer areaId, String areaName, int total, int unchecked, int notFound, int ended,
			int notPublic, int listed) {
	}
}
