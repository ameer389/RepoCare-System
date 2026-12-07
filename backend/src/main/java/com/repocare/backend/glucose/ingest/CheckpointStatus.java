package com.repocare.backend.glucose.ingest;

/** What happened to a requested checkpoint advance. */
public enum CheckpointStatus {
    /** The run did not ask to move the checkpoint (for example a CSV import). */
    NOT_REQUESTED,
    /** Moved forward; the version increased by one. */
    ADVANCED,
    /** Kept in place because the run did not store everything; the next run re-reads the same window. */
    HELD_AFTER_FAILURE,
    /** Another run moved the checkpoint since the caller read it; kept as the other run left it. */
    REJECTED_STALE_VERSION,
    /** The new watermark is older than the stored one; kept. */
    REJECTED_REGRESSION,
    /** The run summary could not be saved; the checkpoint did not move. Stored records are unaffected. */
    NOT_RECORDED
}
