package com.mlops.modellifecycle.domain;

/** The business key of a model, for example ML-17. It is unique in the registry. */
public record ModelKey(String value) {

    public ModelKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("ModelKey cannot be null or blank");
        }
        value = value.trim();
    }
}
