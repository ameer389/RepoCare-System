package com.repocare.backend.healthsummary.evidence;

/**
 * One half-open score band {@code [lowerInclusive, upperExclusive)}. A null bound is unbounded.
 * {@code points} is null for a band that cannot be scored (for example the glucose diagnostic range).
 */
public record ScoreBand(Double lowerInclusive, Double upperExclusive, Integer points) {

    public boolean scorable() {
        return points != null;
    }
}
