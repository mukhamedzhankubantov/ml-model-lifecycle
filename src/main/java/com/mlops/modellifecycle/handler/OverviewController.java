package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.service.OverviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/overview")
@Tag(name = "Overview", description = "Numbers over all models, however many there are")
public class OverviewController {
    private final OverviewService overview;

    public OverviewController(OverviewService overview) {
        this.overview = overview;
    }

    @GetMapping
    @Operation(summary = "Counts per status, the biggest frameworks and algorithms, the best models and the last two weeks",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "The numbers of the Overview page",
            content = @Content(schema = @Schema(implementation = OverviewResponse.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public OverviewResponse overview(
            @Parameter(description = "Your distance from UTC in minutes (UTC+5 is 300); it decides where a day ends")
            @RequestParam(defaultValue = "0") int offsetMinutes) {
        return OverviewResponse.from(overview.overview(offsetMinutes));
    }
}
