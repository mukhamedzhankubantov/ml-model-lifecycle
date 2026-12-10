package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.Overview;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record OverviewResponse(
        StatusCountsResponse counts,
        Double averageProductionAccuracy,
        List<Count> frameworks,
        List<Count> algorithms,
        List<Ranked> bestByF1,
        List<Ranked> productionByAccuracy,
        List<Day> stepsPerDay) {

    public record Count(String label, long count) {
    }

    public record Ranked(UUID id, String name, String version, double value) {
    }

    public record Day(LocalDate day, long steps) {
    }

    public static OverviewResponse from(Overview overview) {
        return new OverviewResponse(
                StatusCountsResponse.from(overview.counts()),
                overview.averageProductionAccuracy(),
                overview.frameworks().stream().map(c -> new Count(c.label(), c.count())).toList(),
                overview.algorithms().stream().map(c -> new Count(c.label(), c.count())).toList(),
                overview.bestByF1().stream().map(OverviewResponse::ranked).toList(),
                overview.productionByAccuracy().stream().map(OverviewResponse::ranked).toList(),
                overview.stepsPerDay().stream().map(d -> new Day(d.day(), d.steps())).toList());
    }

    private static Ranked ranked(Overview.Ranked r) {
        return new Ranked(r.id(), r.name(), r.version(), r.value());
    }
}
