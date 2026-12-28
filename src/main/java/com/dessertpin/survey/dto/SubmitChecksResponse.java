package com.dessertpin.survey.dto;

import com.dessertpin.survey.SurveyOutcome;

public record SubmitChecksResponse(boolean alreadyRecorded, int recorded, int supplySignals) {

	public static SubmitChecksResponse from(SurveyOutcome o) {
		return new SubmitChecksResponse(o.alreadyRecorded(), o.recorded(), o.supplySignals());
	}
}
