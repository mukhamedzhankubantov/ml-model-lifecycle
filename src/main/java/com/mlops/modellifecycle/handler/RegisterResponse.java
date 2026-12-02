package com.mlops.modellifecycle.handler;

import io.swagger.v3.oas.annotations.media.Schema;

public record RegisterResponse(
        @Schema(example = "aigerim") String username,
        @Schema(description = "Always USER: the admin account is not created here", example = "USER") String role
) {
}
