package com.mlops.modellifecycle.domain;

/** The status table of the README: only DRAFT to EVALUATED and EVALUATED to PRODUCTION are allowed. */
public final class StatusTableRule implements ModelRule {

    @Override
    public void check(ModelStatus from, ModelStatus to, double accuracy) {
        boolean allowed = (from instanceof ModelStatus.Draft && to instanceof ModelStatus.Evaluated)
                || (from instanceof ModelStatus.Evaluated && to instanceof ModelStatus.Production);
        if (allowed) {
            return;
        }
        if (from instanceof ModelStatus.Draft && to instanceof ModelStatus.Production) {
            throw new PolicyViolation("a DRAFT model has no measured accuracy yet, evaluate it before PRODUCTION");
        }
        if (from instanceof ModelStatus.Production) {
            throw new PolicyViolation("a PRODUCTION model is already serving, it does not move back");
        }
        throw new PolicyViolation("a model cannot move from " + from.name() + " to " + to.name());
    }
}
