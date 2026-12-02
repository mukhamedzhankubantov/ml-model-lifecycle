package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.service.UserRegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Log in and get a short-lived access token")
public class RegistrationController {

    private final UserRegistrationService registration;

    public RegistrationController(UserRegistrationService registration) {
        this.registration = registration;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account. The role is always USER; any role in the body is ignored")
    @ApiResponse(responseCode = "201", description = "Account created with the USER role",
            content = @Content(schema = @Schema(implementation = RegisterResponse.class)))
    @ApiResponse(responseCode = "400", description = "VALIDATION: username or password does not fit the rules",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "USERNAME_TAKEN: this username already exists",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        String role = registration.register(request.username(), request.password());
        return new RegisterResponse(request.username().trim(), role);
    }
}
