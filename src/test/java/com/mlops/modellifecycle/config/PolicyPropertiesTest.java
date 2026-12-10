package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyPropertiesTest {

    @EnableConfigurationProperties(PolicyProperties.class)
    static class Enable {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Enable.class);

    @Test
    void defaultsAreEightyPercentAccuracySeventyPercentF1AndHalfASecond() {
        runner.run(context -> {
            PolicyProperties limits = context.getBean(PolicyProperties.class);
            assertEquals(0.80, limits.minAccuracy());
            assertEquals(0.70, limits.minF1());
            assertEquals(500.0, limits.maxLatencyMs());
        });
    }

    @Test
    void valuesCanBeChangedInTheConfiguration() {
        runner.withPropertyValues("app.policy.min-accuracy=0.9", "app.policy.min-f1=0.6",
                        "app.policy.max-latency-ms=250")
                .run(context -> {
                    PolicyProperties limits = context.getBean(PolicyProperties.class);
                    assertEquals(0.9, limits.minAccuracy());
                    assertEquals(0.6, limits.minF1());
                    assertEquals(250.0, limits.maxLatencyMs());
                });
    }

    @Test
    void aThresholdOutsideItsRangeStopsTheStartup() {
        runner.withPropertyValues("app.policy.min-f1=1.5")
                .run(context -> assertTrue(context.getStartupFailure() != null));
    }

    @Test
    void invalidValuesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> new PolicyProperties(0, 0.7, 500));
        assertThrows(IllegalArgumentException.class, () -> new PolicyProperties(1.1, 0.7, 500));
        assertThrows(IllegalArgumentException.class, () -> new PolicyProperties(0.8, -0.1, 500));
        assertThrows(IllegalArgumentException.class, () -> new PolicyProperties(0.8, 0.7, 0));
        assertDoesNotThrow(() -> new PolicyProperties(1, 0, 1));
    }
}
