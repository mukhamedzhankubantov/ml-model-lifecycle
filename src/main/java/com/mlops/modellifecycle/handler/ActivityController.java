package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.service.ActivityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/activity")
@Tag(name = "Activity", description = "What happened to the models, newest first")
public class ActivityController {
    private final ActivityService activity;

    public ActivityController(ActivityService activity) {
        this.activity = activity;
    }

    @GetMapping
    @Operation(summary = "The newest steps of all models (limit 1 to 500, default 100)",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Registered, evaluated, promoted and rejected steps",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = ActivityResponse.class))))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<ActivityResponse> recent(@RequestParam(defaultValue = "" + ActivityService.DEFAULT_LIMIT) int limit) {
        return activity.recent(limit).stream().map(ActivityResponse::from).toList();
    }
}
