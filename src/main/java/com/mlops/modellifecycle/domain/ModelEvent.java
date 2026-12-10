package com.mlops.modellifecycle.domain;

import java.time.Instant;

/** One step in the life of a model: who moved it, from where to where, and when. */
public record ModelEvent(String type, ModelStatus from, ModelStatus to, String actor, Double accuracy,
                         String note, Instant at) {
    public static final String REGISTERED = "REGISTERED";
    public static final String EVALUATED = "EVALUATED";
    public static final String PROMOTED = "PROMOTED";
    public static final String REJECTED = "REJECTED";
}
