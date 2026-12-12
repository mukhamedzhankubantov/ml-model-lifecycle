package com.mlops.modellifecycle.security;

/** The two roles of the product. The token carries them without the ROLE_ prefix. */
public final class Roles {
    /** Junior: registers, reads and evaluates models. */
    public static final String SCIENTIST = "SCIENTIST";
    /** Senior: the only one who may promote a model to PRODUCTION. */
    public static final String LEAD = "LEAD";

    private Roles() {
    }
}
