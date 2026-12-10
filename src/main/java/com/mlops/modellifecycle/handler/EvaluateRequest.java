package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ModelMetrics;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

public record EvaluateRequest(
        @Schema(description = "Measured precision, 0 to 1", example = "0.88")
        @DecimalMin(value = "0.0", message = "precision must be between 0 and 1")
        @DecimalMax(value = "1.0", message = "precision must be between 0 and 1")
        Double precision,

        @Schema(description = "Measured recall, 0 to 1", example = "0.81")
        @DecimalMin(value = "0.0", message = "recall must be between 0 and 1")
        @DecimalMax(value = "1.0", message = "recall must be between 0 and 1")
        Double recall,

        @Schema(description = "Measured F1 score, 0 to 1", example = "0.84")
        @DecimalMin(value = "0.0", message = "f1 must be between 0 and 1")
        @DecimalMax(value = "1.0", message = "f1 must be between 0 and 1")
        Double f1,

        @Schema(description = "Prediction time in milliseconds", example = "35")
        @DecimalMin(value = "0.0", message = "latencyMs must not be negative")
        Double latencyMs
) {
    public ModelMetrics metrics() {
        return new ModelMetrics(precision, recall, f1, latencyMs);
    }
}
