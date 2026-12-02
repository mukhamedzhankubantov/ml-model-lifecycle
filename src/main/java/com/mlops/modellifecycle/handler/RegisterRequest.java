package com.mlops.modellifecycle.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RegisterRequest(
        @Schema(description = "3-32 letters, digits, dot, underscore or dash", example = "aigerim",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "username must not be blank")
        @Pattern(regexp = "^[A-Za-z0-9_.-]{3,32}$",
                message = "username must be 3-32 letters, digits, '.', '_' or '-'")
        String username,

        @Schema(description = "8-72 printable ASCII characters", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "password must not be blank")
        @Pattern(regexp = "^[\\x20-\\x7E]{8,72}$",
                message = "password must be 8-72 printable ASCII characters")
        String password
) {
    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", password=***]";
    }
}
