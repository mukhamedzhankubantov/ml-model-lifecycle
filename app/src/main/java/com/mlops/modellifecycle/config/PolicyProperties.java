package com.mlops.modellifecycle.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** What a model has to reach before it may go to production. */
@ConfigurationProperties(prefix = "app.policy")
public record PolicyProperties(@DefaultValue("0.80") double minAccuracy) {

    public PolicyProperties {
        if (minAccuracy <= 0 || minAccuracy > 1) {
            throw new IllegalArgumentException("app.policy.min-accuracy must be above 0 and at most 1");
        }
    }
}
