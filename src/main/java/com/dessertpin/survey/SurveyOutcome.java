package com.dessertpin.survey;

public record SurveyOutcome(boolean alreadyRecorded, int recorded, int supplySignals, boolean fullSurvey) {
}
