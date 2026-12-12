package com.mlops.modellifecycle.domain;

import java.util.UUID;

/** The surrogate id of a model. A null or blank value never becomes an id. */
public record ModelId(UUID value) {

    public ModelId {
        if (value == null) {
            throw new IllegalArgumentException("ModelId value cannot be null");
        }
    }

    public static ModelId newId() {
        return new ModelId(UUID.randomUUID());
    }

    public static ModelId of(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("ModelId cannot be null or blank");
        }
        return new ModelId(UUID.fromString(text.trim()));
    }
}
