package com.mlops.modellifecycle.domain;

import java.time.Instant;

public record ModelItem(ModelId id, ModelKey key, ModelStatus status, String name,
                        ModelDetails details, String owner, Double accuracy, String decisionNote,
                        Instant createdAt, Instant updatedAt) {

    public ModelItem(ModelId id, ModelKey key, ModelStatus status, String name) {
        this(id, key, status, name, ModelDetails.none(), null, null, null, null, null);
    }
}
