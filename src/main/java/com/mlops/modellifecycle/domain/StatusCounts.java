package com.mlops.modellifecycle.domain;

/** How many models are in each status. {@code total} is the sum, it is never read from anywhere else. */
public record StatusCounts(long draft, long evaluated, long production, long rejected) {

    public long total() {
        return draft + evaluated + production + rejected;
    }
}
