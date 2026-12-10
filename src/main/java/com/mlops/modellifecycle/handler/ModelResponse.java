package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ModelItem;

import java.time.Instant;
import java.util.UUID;

public record ModelResponse(UUID id, String businessKey, String status, String name,
                            String description, String algorithm, String framework, String version,
                            String owner, Double accuracy, Double precision, Double recall, Double f1,
                            Double latencyMs, String decisionNote, Instant createdAt, Instant updatedAt) {

    public static ModelResponse from(ModelItem item) {
        return new ModelResponse(
                item.id().getValue(),
                item.key().getValue(),
                item.status().name(),
                item.name(),
                item.details().description(),
                item.details().algorithm(),
                item.details().framework(),
                item.details().version(),
                item.owner(),
                item.accuracy(),
                item.details().metrics().precision(),
                item.details().metrics().recall(),
                item.details().metrics().f1(),
                item.details().metrics().latencyMs(),
                item.decisionNote(),
                item.createdAt(),
                item.updatedAt());
    }
}
