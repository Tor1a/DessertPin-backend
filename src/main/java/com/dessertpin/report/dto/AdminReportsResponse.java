package com.dessertpin.report.dto;

import java.util.List;

public record AdminReportsResponse(List<ReportGroup> pending, List<ReportGroup> recent) {
}
