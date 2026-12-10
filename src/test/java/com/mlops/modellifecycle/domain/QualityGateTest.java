package com.mlops.modellifecycle.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityGateTest {

    private final QualityGate gate = new QualityGate(0.70, 500);

    @Test
    void nothingMeasuredPasses() {
        assertDoesNotThrow(() -> gate.check(ModelMetrics.none()));
    }

    @Test
    void goodValuesPass() {
        assertDoesNotThrow(() -> gate.check(new ModelMetrics(0.5, 0.5, 0.85, 120.0)));
    }

    @Test
    void valuesExactlyOnTheLimitPass() {
        assertDoesNotThrow(() -> gate.check(new ModelMetrics(null, null, 0.70, 500.0)));
    }

    @Test
    void f1BelowTheLimitIsRefusedWithBothNumbers() {
        PolicyViolation e = assertThrows(PolicyViolation.class,
                () -> gate.check(new ModelMetrics(null, null, 0.69, null)));

        assertTrue(e.getMessage().contains("0.69"));
        assertTrue(e.getMessage().contains("0.7"));
    }

    @Test
    void latencyAboveTheLimitIsRefusedWithBothNumbers() {
        PolicyViolation e = assertThrows(PolicyViolation.class,
                () -> gate.check(new ModelMetrics(null, null, null, 501.0)));

        assertTrue(e.getMessage().contains("501.0"));
        assertTrue(e.getMessage().contains("500.0"));
    }

    @Test
    void lowPrecisionOrRecallAloneDoNotBlock() {
        assertDoesNotThrow(() -> gate.check(new ModelMetrics(0.1, 0.1, null, null)));
    }
}
