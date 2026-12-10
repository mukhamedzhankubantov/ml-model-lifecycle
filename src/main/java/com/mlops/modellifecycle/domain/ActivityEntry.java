package com.mlops.modellifecycle.domain;

import java.time.Instant;
import java.util.UUID;

/** One step in the life of some model, with enough about the model to show it in a feed. */
public record ActivityEntry(String type, ModelStatus from, ModelStatus to, String actor, Double accuracy,
                            String note, Instant at, UUID modelId, String modelName, String businessKey,
                            String version) {
}
