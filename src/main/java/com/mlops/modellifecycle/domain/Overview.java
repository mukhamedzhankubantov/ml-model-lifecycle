package com.mlops.modellifecycle.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The numbers behind the Overview page, worked out over all models, not over one page of them. */
public record Overview(
        StatusCounts counts,
        Double averageProductionAccuracy,
        List<Count> frameworks,
        List<Count> algorithms,
        List<Ranked> bestByF1,
        List<Ranked> productionByAccuracy,
        List<Day> stepsPerDay) {

    /** A label and how many models carry it ("Not set" for models that have none). */
    public record Count(String label, long count) {
    }

    /** One model with the value it is ranked by. */
    public record Ranked(UUID id, String name, String version, double value) {
    }

    /** How many history steps happened on one day. Days with no step are left out. */
    public record Day(LocalDate day, long steps) {
    }
}
