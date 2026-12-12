package com.mlops.modellifecycle.domain;

/** The stop-factor: a model below the accuracy threshold never reaches PRODUCTION. */
public final class AccuracyStopRule implements ModelRule {

    private final double minAccuracy;

    public AccuracyStopRule(double minAccuracy) {
        if (minAccuracy < 0 || minAccuracy > 1) {
            throw new IllegalArgumentException("minAccuracy must be between 0 and 1");
        }
        this.minAccuracy = minAccuracy;
    }

    @Override
    public void check(ModelStatus from, ModelStatus to, double accuracy) {
        if (to instanceof ModelStatus.Production && accuracy < minAccuracy) {
            throw new PolicyViolation("accuracy " + accuracy + " is below the " + minAccuracy
                    + " that PRODUCTION requires");
        }
    }
}
