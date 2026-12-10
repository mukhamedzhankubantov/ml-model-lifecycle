package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelPage;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelSort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.service.ModelDraftService;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRejectionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/models")
@Tag(name = "Models", description = "Register and read ML models")
public class ModelController {
    static final String TOTAL_COUNT = "X-Total-Count";

    private final ModelRegistrationService service;
    private final ModelPromotionService promotion;
    private final ModelEvaluationService evaluation;
    private final ModelRejectionService rejection;
    private final ModelDraftService drafts;

    public ModelController(ModelRegistrationService service, ModelPromotionService promotion,
                           ModelEvaluationService evaluation, ModelRejectionService rejection,
                           ModelDraftService drafts) {
        this.service = service;
        this.promotion = promotion;
        this.evaluation = evaluation;
        this.rejection = rejection;
        this.drafts = drafts;
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + Roles.ADMIN));
    }

    @PostMapping
    @Operation(summary = "Register a new model in DRAFT status",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "201", description = "Created; Location points to the new model",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: a field is blank, too long, or the body is not JSON",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "DUPLICATE: the business key is already registered",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ModelResponse> create(@Valid @RequestBody CreateModelRequest request,
                                                Authentication authentication) {
        ModelItem item = service.register(
                ModelId.newId(),
                new ModelKey(request.businessKey()),
                request.name(),
                request.details(),
                authentication.getName());

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(item.id().getValue())
                .toUri();

        return ResponseEntity.created(location).body(ModelResponse.from(item));
    }

    @GetMapping
    @Operation(summary = "List models one page at a time (size 1 to 500, default 500); X-Total-Count says how many match",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "One page of the models that match, in the order asked for",
            headers = @Header(name = TOTAL_COUNT, description = "How many models match in all, not only on this page",
                    schema = @Schema(type = "integer", format = "int64")),
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = ModelResponse.class))))
    @ApiResponse(responseCode = "400", description = "VALIDATION: status or sort is not one of the known values, or a number is not a number",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<List<ModelResponse>> list(
            @Parameter(description = "Page number, from 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Models per page, 1 to 500") @RequestParam(defaultValue = "500") int size,
            @Parameter(description = "Only models in this status") @RequestParam(required = false) ModelStatus status,
            @Parameter(description = "Only models whose name, key, owner, algorithm, framework or description contains this text")
            @RequestParam(required = false) String q,
            @Parameter(description = "Only models of this owner") @RequestParam(required = false) String owner,
            @Parameter(description = "NEWEST (default), UPDATED, WAITING (longest unchanged first), NAME or ACCURACY")
            @RequestParam(defaultValue = "NEWEST") ModelSort sort) {
        ModelPage result = service.page(new ModelQuery(status, q, owner, sort), page, size);
        return ResponseEntity.ok()
                .header(TOTAL_COUNT, String.valueOf(result.total()))
                .body(result.items().stream().map(ModelResponse::from).toList());
    }

    @GetMapping("/stats")
    @Operation(summary = "How many models are in each status; with owner, only that person's models",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Counts per status and their total",
            content = @Content(schema = @Schema(implementation = StatusCountsResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public StatusCountsResponse stats(
            @Parameter(description = "Only models of this owner") @RequestParam(required = false) String owner) {
        return StatusCountsResponse.from(service.counts(owner));
    }

    @GetMapping("/{id}/events")
    @Operation(summary = "Read the history of one model, oldest first",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Registered, evaluated and promoted steps",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = ModelEventResponse.class))))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<ModelEventResponse> history(@PathVariable UUID id) {
        return service.history(new ModelId(id)).stream().map(ModelEventResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read one model by its UUID",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "The model",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse get(@PathVariable UUID id) {
        return ModelResponse.from(service.get(new ModelId(id)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a DRAFT model (its owner or the admin); a field left out is cleared",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Edited; the body carries the model as it is now",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: a field is blank, too long or out of range, or the id is not a UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: the caller is neither the owner nor the admin; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: only a DRAFT model can be edited; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse update(@PathVariable UUID id,
                                @Valid @RequestBody UpdateModelRequest request,
                                Authentication authentication) {
        return ModelResponse.from(drafts.update(
                new ModelId(id), authentication.getName(), isAdmin(authentication),
                request.name(), request.details()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a DRAFT model with its history (its owner or the admin)",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "400", description = "VALIDATION: the id is not a UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: the caller is neither the owner nor the admin; the model stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: only a DRAFT model can be deleted; the model stays",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication authentication) {
        drafts.delete(new ModelId(id), authentication.getName(), isAdmin(authentication));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/evaluate")
    @Operation(summary = "Move a DRAFT model to EVALUATED (both roles); measured values are optional",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Evaluated; the body carries the new status",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: only a DRAFT model can be evaluated",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse evaluate(@PathVariable UUID id,
                                  @Valid @RequestBody(required = false) EvaluateRequest request,
                                  Authentication authentication) {
        ModelMetrics metrics = request == null ? ModelMetrics.none() : request.metrics();
        return ModelResponse.from(evaluation.evaluate(new ModelId(id), authentication.getName(), metrics));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject an EVALUATED model with a reason (ADMIN only); REJECTED is final",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Rejected; the body carries the new status and the reason",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: the reason is blank or too long, or the id is not a UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: the token's role is not ADMIN; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: only an EVALUATED model can be rejected; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse reject(@PathVariable UUID id,
                                @Valid @RequestBody RejectRequest request,
                                Authentication authentication) {
        return ModelResponse.from(rejection.reject(new ModelId(id), authentication.getName(), request.reason()));
    }

    @PostMapping("/{id}/promote")
    @Operation(summary = "Promote a model to PRODUCTION (ADMIN only)",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Promoted; the body carries the new status",
            content = @Content(schema = @Schema(implementation = ModelResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: accuracy is missing, outside 0..1, or the id is not a UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: the token's role is not ADMIN; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no model with this UUID",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "POLICY_VIOLATION: the policy forbids this move; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "DOWNSTREAM_REJECTED: the registry refused the publish request (4xx); the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "DOWNSTREAM: the registry timed out, returned 429 or 5xx; the model is unchanged",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ModelResponse promote(@PathVariable UUID id,
                                 @Valid @RequestBody PromoteRequest request,
                                 Authentication authentication) {
        return ModelResponse.from(
                promotion.promote(new ModelId(id), authentication.getName(), request.accuracy()));
    }
}