package com.mlops.modellifecycle.dto;

import com.mlops.modellifecycle.domain.ModelItem;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/** What the API says about a model. A record of its own: the JPA entity never reaches Jackson. */
public record ModelResponse(
        @Schema(description = "Surrogate id, the one used in the path") UUID id,
        @Schema(description = "Business key", example = "ML-17") String businessKey,
        @Schema(description = "Model name", example = "Churn model") String name,
        @Schema(description = "DRAFT, EVALUATED or PRODUCTION", example = "DRAFT") String status,
        @Schema(description = "Measured accuracy, null until evaluated", example = "0.91") Double accuracy,
        Instant createdAt) {

    public static ModelResponse from(ModelItem item) {
        return new ModelResponse(item.id().value(), item.key().value(), item.name(),
                item.status().name(), item.accuracy(), item.createdAt());
    }
}
