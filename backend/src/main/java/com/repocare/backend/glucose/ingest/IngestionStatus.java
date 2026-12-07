package com.repocare.backend.glucose.ingest;

/** Outcome of one ingestion run. Rejected records do not make a run fail; storage failures do. */
public enum IngestionStatus {
    /** Every valid record was stored (or already present). */
    SUCCEEDED,
    /** Some buckets were stored, at least one failed. Stored buckets stay; re-running the same input is safe. */
    PARTIAL_FAILURE,
    /** Nothing could be stored. */
    FAILED
}
