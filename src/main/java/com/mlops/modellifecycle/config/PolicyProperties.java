package com.mlops.modellifecycle.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What a model has to reach before it may go to production.
 * Accuracy is always checked. F1 and latency are checked only when they were measured.
 */
@ConfigurationProperties(prefix = "app.policy")
public record PolicyProperties(
        @DefaultValue("0.80") double minAccuracy,
        @DefaultValue("0.70") double minF1,
        @DefaultValue("500") double maxLatencyMs) {

    public PolicyProperties {
        if (minAccuracy <= 0 || minAccuracy > 1) {
            throw new IllegalArgumentException("app.policy.min-accuracy must be above 0 and at most 1");
        }
        if (minF1 < 0 || minF1 > 1) {
            throw new IllegalArgumentException("app.policy.min-f1 must be between 0 and 1");
        }
        if (maxLatencyMs <= 0) {
            throw new IllegalArgumentException("app.policy.max-latency-ms must be positive");
        }
    }
}
