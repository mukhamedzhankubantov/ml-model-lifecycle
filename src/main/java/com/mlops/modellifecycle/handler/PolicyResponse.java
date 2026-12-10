package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.PolicyProperties;
import io.swagger.v3.oas.annotations.media.Schema;

public record PolicyResponse(
        @Schema(description = "Lowest accuracy (0 to 1) a model needs to go to production", example = "0.8")
        double minAccuracy,

        @Schema(description = "Lowest F1 (0 to 1) for production. Held against a model only if F1 was measured",
                example = "0.7")
        double minF1,

        @Schema(description = "Highest latency in ms for production. Held against a model only if it was measured",
                example = "500")
        double maxLatencyMs
) {
    public static PolicyResponse from(PolicyProperties limits) {
        return new PolicyResponse(limits.minAccuracy(), limits.minF1(), limits.maxLatencyMs());
    }
}
