package com.mlops.modellifecycle.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateModelRequest(
        @Schema(description = "Human-readable number, unique", example = "ML-17",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "must not be blank")
        @Size(max = 64, message = "must be at most 64 characters")
        String businessKey,

        @Schema(description = "Model name, up to 120 characters", example = "Churn model",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 120)
        @NotBlank(message = "must not be blank")
        @Size(max = 120, message = "must be at most 120 characters")
        String name
) {
}
