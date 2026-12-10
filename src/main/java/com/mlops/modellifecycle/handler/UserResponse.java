package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.UserSummary;

import java.time.Instant;

public record UserResponse(String username, String role, Instant createdAt, int models, int steps,
                           Instant lastActiveAt) {

    public static UserResponse from(UserSummary user) {
        return new UserResponse(user.username(), user.role(), user.createdAt(), user.models(), user.steps(),
                user.lastActiveAt());
    }
}
