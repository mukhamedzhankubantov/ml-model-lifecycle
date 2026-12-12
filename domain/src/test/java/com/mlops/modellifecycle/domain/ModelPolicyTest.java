package com.mlops.modellifecycle.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelPolicyTest {

    private final ModelPolicy policy = new ModelPolicy(
            ModelRule.allOf(new StatusTableRule(), new AccuracyStopRule(0.80)));

    /** The same four rows as the status table in the README. */
    @ParameterizedTest(name = "{0} -> {1} at {2}: {3}")
    @CsvSource({
            "DRAFT,     EVALUATED,  0.90, allowed",
            "EVALUATED, PRODUCTION, 0.90, allowed",
            "DRAFT,     PRODUCTION, 0.90, forbidden",
            "EVALUATED, PRODUCTION, 0.50, forbidden"
    })
    void statusTable(String from, String to, double accuracy, String result) {
        ModelStatus source = ModelStatus.of(from);
        ModelStatus target = ModelStatus.of(to);

        if (result.equals("allowed")) {
            assertEquals(target, policy.move(source, target, accuracy));
        } else {
            assertThrows(IllegalStateException.class, () -> policy.move(source, target, accuracy));
        }
    }

    @ParameterizedTest(name = "{0} -> {1} is forbidden")
    @CsvSource({
            "PRODUCTION, DRAFT",
            "PRODUCTION, EVALUATED",
            "EVALUATED,  DRAFT",
            "DRAFT,      DRAFT"
    })
    void everyOtherMoveIsForbidden(String from, String to) {
        assertThrows(IllegalStateException.class,
                () -> policy.move(ModelStatus.of(from), ModelStatus.of(to), 0.99));
    }

    @Test
    void accuracyExactlyOnTheThresholdPasses() {
        assertEquals(ModelStatus.PRODUCTION,
                policy.move(ModelStatus.EVALUATED, ModelStatus.PRODUCTION, 0.80));
    }

    @Test
    void theViolationIsAnIllegalStateException() {
        assertThrows(IllegalStateException.class,
                () -> policy.move(ModelStatus.DRAFT, ModelStatus.PRODUCTION, 0.99));
    }
}
