package com.mlops.modellifecycle.domain;

/**
 * Where a model is in its life: DRAFT, then EVALUATED, then PRODUCTION.
 * Sealed, so a switch over a status is checked by the compiler and nobody invents a fourth one by accident.
 */
public sealed interface ModelStatus {

    ModelStatus DRAFT = new Draft();
    ModelStatus EVALUATED = new Evaluated();
    ModelStatus PRODUCTION = new Production();

    String name();

    record Draft() implements ModelStatus {
        @Override
        public String name() {
            return "DRAFT";
        }
    }

    record Evaluated() implements ModelStatus {
        @Override
        public String name() {
            return "EVALUATED";
        }
    }

    record Production() implements ModelStatus {
        @Override
        public String name() {
            return "PRODUCTION";
        }
    }

    static ModelStatus of(String name) {
        if (name == null) {
            throw new IllegalArgumentException("status cannot be null");
        }
        return switch (name) {
            case "DRAFT" -> DRAFT;
            case "EVALUATED" -> EVALUATED;
            case "PRODUCTION" -> PRODUCTION;
            default -> throw new IllegalArgumentException("unknown status: " + name);
        };
    }
}
