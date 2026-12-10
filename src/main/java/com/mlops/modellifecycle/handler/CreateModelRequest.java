package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelMetrics;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateModelRequest(
        @Schema(description = "Human-readable number, unique", example = "ML-17",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "business key must not be blank")
        String businessKey,

        @Schema(description = "Model name, up to 120 characters", example = "Churn model",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 120)
        @NotBlank(message = "name must not be blank")
        @Size(max = 120, message = "name size must be between 0 and 120")
        String name,

        @Schema(description = "What the model does, up to 500 characters",
                example = "Predicts which customers leave in the next 30 days", maxLength = 500)
        @Size(max = 500, message = "description size must be between 0 and 500")
        String description,

        @Schema(description = "Algorithm, up to 60 characters", example = "Gradient boosting", maxLength = 60)
        @Size(max = 60, message = "algorithm size must be between 0 and 60")
        String algorithm,

        @Schema(description = "Framework or library, up to 60 characters", example = "XGBoost", maxLength = 60)
        @Size(max = 60, message = "framework size must be between 0 and 60")
        String framework,

        @Schema(description = "Model version, up to 20 characters; 1.0.0 when left out",
                example = "1.0.0", maxLength = 20)
        @Size(max = 20, message = "version size must be between 0 and 20")
        String version,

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
    public CreateModelRequest(String businessKey, String name) {
        this(businessKey, name, null, null, null, null, null, null, null, null);
    }

    public ModelDetails details() {
        return new ModelDetails(description, algorithm, framework, version,
                new ModelMetrics(precision, recall, f1, latencyMs));
    }
}
