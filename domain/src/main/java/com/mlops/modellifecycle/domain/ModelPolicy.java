package com.mlops.modellifecycle.domain;

import java.util.Objects;

/** Asks the rules and answers with the new status, or throws {@link IllegalStateException}. */
public final class ModelPolicy {

    private final ModelRule rule;

    public ModelPolicy(ModelRule rule) {
        this.rule = Objects.requireNonNull(rule, "rule");
    }

    /** The new status when the move is allowed; a {@link PolicyViolation} (an IllegalStateException) when not. */
    public ModelStatus move(ModelStatus from, ModelStatus to, double accuracy) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        rule.check(from, to, accuracy);
        return to;
    }
}
