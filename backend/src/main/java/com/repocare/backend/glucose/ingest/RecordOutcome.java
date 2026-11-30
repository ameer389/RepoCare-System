package com.repocare.backend.glucose.ingest;

/** What ingestion did with one source record. */
public enum RecordOutcome {
    /** New record, stored. */
    ACCEPTED,
    /** Newer source revision of a stored record (later modification time): content replaced. */
    UPDATED,
    /** Already stored with the same content: nothing changed. */
    DUPLICATE,
    /** Older source revision than the stored one (out-of-order arrival): ignored. */
    STALE,
    /** Different content that cannot be ordered against the stored record: kept beside it and flagged. */
    CONFLICTING,
    /** Failed validation; see the rejection reason. Never stored. */
    REJECTED,
    /** Valid, but its bucket could not be written (storage failure). A retry is safe. */
    FAILED
}
