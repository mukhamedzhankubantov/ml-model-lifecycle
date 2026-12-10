package com.mlops.modellifecycle.domain;

/** The orders a model list can have. The names are the only values the API accepts, so no text reaches the SQL. */
public enum ModelSort {
    /** Registered last comes first. */
    NEWEST,
    /** Changed last comes first. */
    UPDATED,
    /** Changed longest ago comes first: the order of a review queue. */
    WAITING,
    /** A to Z. */
    NAME,
    /** Highest accuracy first; models without one come last. */
    ACCURACY
}
