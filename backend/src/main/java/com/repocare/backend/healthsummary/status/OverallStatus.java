package com.repocare.backend.healthsummary.status;

/** General non-diagnostic status. Priority: ATTENTION > INCOMPLETE > GOOD. */
public enum OverallStatus {
    GOOD,
    ATTENTION,
    INCOMPLETE
}
