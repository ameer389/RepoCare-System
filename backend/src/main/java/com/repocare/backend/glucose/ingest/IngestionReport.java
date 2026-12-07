package com.repocare.backend.glucose.ingest;

import com.repocare.backend.glucose.normalize.RejectionReason;
import java.util.List;

/**
 * Everything one ingestion call did, returned to the caller (it is not stored except as {@link RunSummary}).
 *
 * @param records one entry per input record, in input order
 */
public record IngestionReport(
        GlucoseCollection collection,
        RunSummary summary,
        CheckpointStatus checkpoint,
        List<RecordResult> records
) {

    public IngestionReport {
        records = records == null ? List.of() : List.copyOf(records);
    }

    /**
     * @param index     position in the input list
     * @param recordKey canonical key, or {@code null} for a rejected record
     * @param rejection why it was rejected, or {@code null}
     */
    public record RecordResult(int index, String recordKey, RecordOutcome outcome, RejectionReason rejection) {
    }

    public IngestionStatus status() {
        return summary.status();
    }
}
