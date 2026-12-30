package com.dessertpin.survey.dto;

/**
 * 조사 대상 매장 수. unchecked는 미조사, overdue는 조사한 적 있고 기한이 지난 수, total은 전체, todo는 할 일 매장 수.
 */
public record SurveyCounts(int unchecked, int overdue, int total, int todo) {
}
