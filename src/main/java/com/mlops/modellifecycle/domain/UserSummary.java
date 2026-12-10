package com.mlops.modellifecycle.domain;

import java.time.Instant;

/** One account as the admin sees it: who it is and how much it has done. Never carries the password hash. */
public record UserSummary(String username, String role, Instant createdAt, int models, int steps,
                          Instant lastActiveAt) {
}
