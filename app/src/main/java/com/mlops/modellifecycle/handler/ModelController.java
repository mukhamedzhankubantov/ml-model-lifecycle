package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.dto.ApiError;
import com.mlops.modellifecycle.dto.CreateModelRequest;
import com.mlops.modellifecycle.dto.EvaluateRequest;
import com.mlops.modellifecycle.dto.ModelResponse;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/models")
@Tag(name = "Models", description = "Register, read, evaluate and promote ML models")
public class ModelController {

    private final ModelRegistrationService registration;
    private final ModelEvaluationService evaluation;
    private final ModelPromotionService promotion;

    public ModelController(ModelRegistrationService registration, ModelEvaluationService evaluation,
                           ModelPromotionService promotion) {
        this.registration = registration;
        this.evaluation = evaluation;
        this.promotion = promotion;
    }

    @PostMapping
    @Operation(summary = "Register a new model in DRAFT status",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "201", description = "Created; Location points to the new model",
            headers = @Header(name = "Location", description = "/api/v1/models/{id}"),
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: a field is blank or too long; the message names it",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "DUPLICATE: this business key is already registered; the first row stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ModelResponse> create(@Valid @RequestBody CreateModelRequest request) {
        ModelItem item = registration.register(new ModelKey(request.businessKey()), request.name().trim());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(item.id().value()).toUri();
        return ResponseEntity.created(location).body(ModelResponse.from(item));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read one model by its UUID",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "The model",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: the id is not a UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this id",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse get(@PathVariable UUID id) {
        return ModelResponse.from(registration.get(new ModelId(id)));
    }

    @PostMapping("/{id}/evaluate")
    @Operation(summary = "Record the measured accuracy: DRAFT to EVALUATED (scientist or lead)",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "The model, now EVALUATED",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: accuracy is missing or outside 0 to 1",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this id",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: only a DRAFT model can be evaluated",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse evaluate(@PathVariable UUID id, @Valid @RequestBody EvaluateRequest request) {
        return ModelResponse.from(evaluation.evaluate(new ModelId(id), request.accuracy()));
    }

    @PostMapping("/{id}/promote")
    @Operation(summary = "The locked action: EVALUATED to PRODUCTION (lead only). Publishes to the registry first.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "The model, now PRODUCTION",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: the scientist role may not promote; the row stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this id",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: not EVALUATED, or accuracy below the threshold",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "DOWNSTREAM_REJECTED: the registry answered with another 4xx; the row stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "DOWNSTREAM: the registry timed out or answered 429/5xx; the row stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse promote(@PathVariable UUID id, Authentication authentication) {
        return ModelResponse.from(promotion.promote(new ModelId(id), authentication.getName()));
    }
}
