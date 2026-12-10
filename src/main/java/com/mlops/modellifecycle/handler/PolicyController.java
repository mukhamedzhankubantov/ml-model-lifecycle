package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.config.PolicyProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/policy")
@Tag(name = "Policy", description = "What a model has to reach before it goes to production")
public class PolicyController {
    private final PolicyProperties limits;

    public PolicyController(PolicyProperties limits) {
        this.limits = limits;
    }

    @GetMapping
    @Operation(summary = "The production thresholds the server enforces",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Minimum accuracy and F1, maximum latency",
            content = @Content(schema = @Schema(implementation = PolicyResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public PolicyResponse policy() {
        return PolicyResponse.from(limits);
    }
}
