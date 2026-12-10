package com.mlops.modellifecycle.domain;

/**
 * What was measured for a model. Every value is optional.
 * precision, recall and f1 are fractions from 0 to 1; latency is in milliseconds.
 */
public record ModelMetrics(Double precision, Double recall, Double f1, Double latencyMs) {

    public static ModelMetrics none() {
        return new ModelMetrics(null, null, null, null);
    }

    public boolean isEmpty() {
        return precision == null && recall == null && f1 == null && latencyMs == null;
    }
}
