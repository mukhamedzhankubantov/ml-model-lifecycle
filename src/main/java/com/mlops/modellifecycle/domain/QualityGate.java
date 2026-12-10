package com.mlops.modellifecycle.domain;

/**
 * The measured values a model needs for PRODUCTION besides accuracy.
 * A value that was never measured is not held against the model; one that was must pass.
 */
public class QualityGate {
    private final double minF1;
    private final double maxLatencyMs;

    public QualityGate(double minF1, double maxLatencyMs) {
        this.minF1 = minF1;
        this.maxLatencyMs = maxLatencyMs;
    }

    public void check(ModelMetrics metrics) {
        if (metrics.f1() != null && metrics.f1() < minF1) {
            throw new PolicyViolation(
                    "Model F1 (" + metrics.f1() + ") is below required threshold (" + minF1 + ") for PRODUCTION!");
        }
        if (metrics.latencyMs() != null && metrics.latencyMs() > maxLatencyMs) {
            throw new PolicyViolation(
                    "Model latency (" + metrics.latencyMs() + " ms) is above allowed limit (" + maxLatencyMs
                            + " ms) for PRODUCTION!");
        }
    }
}
