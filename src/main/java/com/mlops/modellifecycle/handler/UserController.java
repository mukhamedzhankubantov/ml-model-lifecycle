package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.OpenApiConfig;
import com.mlops.modellifecycle.service.UserDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "Who has an account and what they did (admin only)")
public class UserController {
    private final UserDirectoryService directory;

    public UserController(UserDirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping
    @Operation(summary = "All accounts with their model and step counts, the admin first",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER))
    @ApiResponse(responseCode = "200", description = "Username, role, joined date, models owned, steps taken",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = UserResponse.class))))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no token, or the token is bad or expired",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: only the admin may list accounts",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<UserResponse> list() {
        return directory.list().stream().map(UserResponse::from).toList();
    }
}
