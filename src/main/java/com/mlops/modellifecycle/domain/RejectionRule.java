package com.mlops.modellifecycle.domain;

/** REJECTED is entered only from EVALUATED and is never left: a better model is a new registration. */
public class RejectionRule implements ModelRule {
    @Override
    public void check(ModelStatus currentStatus, ModelStatus targetStatus, double accuracy) {
        if (currentStatus == ModelStatus.REJECTED) {
            throw new PolicyViolation("A REJECTED model is final, register a new version instead!");
        }
        if (targetStatus == ModelStatus.REJECTED && currentStatus != ModelStatus.EVALUATED) {
            throw new PolicyViolation("Only an EVALUATED model can be rejected, this one is " + currentStatus + "!");
        }
    }
}
