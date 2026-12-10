package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.StatusCounts;

public record StatusCountsResponse(long total, long draft, long evaluated, long production, long rejected) {

    public static StatusCountsResponse from(StatusCounts counts) {
        return new StatusCountsResponse(counts.total(), counts.draft(), counts.evaluated(), counts.production(),
                counts.rejected());
    }
}
