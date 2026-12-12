package com.mlops.modellifecycle.domain;

import java.util.List;

/** One reason to refuse a status change. It returns quietly when it has no objection. */
public interface ModelRule {

    void check(ModelStatus from, ModelStatus to, double accuracy);

    /** A chain: every rule must agree, the first objection stops the move. */
    static ModelRule allOf(ModelRule... rules) {
        List<ModelRule> chain = List.of(rules);
        return (from, to, accuracy) -> {
            for (ModelRule rule : chain) {
                rule.check(from, to, accuracy);
            }
        };
    }
}
