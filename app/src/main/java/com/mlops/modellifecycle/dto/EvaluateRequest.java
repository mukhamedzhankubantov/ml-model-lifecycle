package com.mlops.modellifecycle.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public record EvaluateRequest(
        @Schema(description = "Measured accuracy, 0 to 1", example = "0.91",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "is required")
        @DecimalMin(value = "0.0", message = "must be between 0 and 1")
        @DecimalMax(value = "1.0", message = "must be between 0 and 1")
        Double accuracy
) {
}
