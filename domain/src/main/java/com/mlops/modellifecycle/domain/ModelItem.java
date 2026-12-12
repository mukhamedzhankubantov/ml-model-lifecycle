package com.mlops.modellifecycle.domain;

import java.time.Instant;

/** One tracked model, as the domain sees it. The accuracy is null until the model is evaluated. */
public record ModelItem(ModelId id, ModelKey key, String name, ModelStatus status, Double accuracy,
                        Instant createdAt) {
}
