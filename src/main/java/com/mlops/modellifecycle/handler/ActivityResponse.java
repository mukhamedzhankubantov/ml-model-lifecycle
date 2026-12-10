package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ActivityEntry;

import java.time.Instant;
import java.util.UUID;

public record ActivityResponse(String type, String fromStatus, String toStatus, String actor, Double accuracy,
                               String note, Instant at, UUID modelId, String modelName, String businessKey,
                               String version) {

    public static ActivityResponse from(ActivityEntry entry) {
        return new ActivityResponse(
                entry.type(),
                entry.from() == null ? null : entry.from().name(),
                entry.to().name(),
                entry.actor(),
                entry.accuracy(),
                entry.note(),
                entry.at(),
                entry.modelId(),
                entry.modelName(),
                entry.businessKey(),
                entry.version());
    }
}
