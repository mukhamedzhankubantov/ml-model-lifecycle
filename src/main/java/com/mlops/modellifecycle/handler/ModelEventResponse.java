package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ModelEvent;

import java.time.Instant;

public record ModelEventResponse(String type, String fromStatus, String toStatus, String actor,
                                 Double accuracy, String note, Instant at) {

    public static ModelEventResponse from(ModelEvent event) {
        return new ModelEventResponse(
                event.type(),
                event.from() == null ? null : event.from().name(),
                event.to().name(),
                event.actor(),
                event.accuracy(),
                event.note(),
                event.at());
    }
}
