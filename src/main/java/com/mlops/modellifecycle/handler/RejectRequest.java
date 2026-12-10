package com.mlops.modellifecycle.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectRequest(
        @Schema(description = "Why the model is not good enough for production, up to 500 characters",
                example = "Recall is 0.41, it misses most fraud cases",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 500)
        @NotBlank(message = "reason must not be blank")
        @Size(max = 500, message = "reason size must be between 0 and 500")
        String reason
) {
}
