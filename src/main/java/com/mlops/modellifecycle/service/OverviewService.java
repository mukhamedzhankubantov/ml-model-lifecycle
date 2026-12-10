package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.Overview;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import com.mlops.modellifecycle.persistence.OverviewJdbc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OverviewService {
    /** The page draws two weeks; one more day is read so the first bar is not cut short by the offset. */
    public static final int DAYS = 15;
    public static final int TOP = 6;
    public static final int MAX_OFFSET_MINUTES = 14 * 60;

    private final ModelJdbc models;
    private final OverviewJdbc overview;

    public OverviewService(ModelJdbc models, OverviewJdbc overview) {
        this.models = models;
        this.overview = overview;
    }

    /** {@code offsetMinutes} is the viewer's distance from UTC (UTC+5 is 300); it only decides where a day ends. */
    @Transactional(readOnly = true)
    public Overview overview(int offsetMinutes) {
        int offset = Math.max(-MAX_OFFSET_MINUTES, Math.min(offsetMinutes, MAX_OFFSET_MINUTES));
        return new Overview(
                models.counts(null),
                overview.averageProductionAccuracy(),
                overview.frameworks(TOP),
                overview.algorithms(TOP),
                overview.bestByF1(5),
                overview.productionByAccuracy(8),
                overview.stepsPerDay(DAYS, offset));
    }
}
