package com.repocare.backend.glucose.model;

/**
 * Who started a bolus. {@link #MANUAL} needs affirmative evidence: the absence of an automatic marker is NOT evidence
 * of manual initiation and yields {@link #UNKNOWN}.
 */
public enum BolusInitiation {
    AUTOMATIC,
    MANUAL,
    UNKNOWN
}
