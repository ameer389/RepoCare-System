package com.repocare.backend.glucose.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * Data-quality and identity flags on a canonical record. Some are set during normalization, {@link #REVISION_CONFLICT}
 * by the merge, and the {@link #DERIVED} ones are recomputed from all records of the same bucket whenever it changes.
 * A record with any {@link #EXCLUDING} flag is stored but must not be counted by analytics.
 */
public enum QualityFlag {
    // ---- normalization ----
    /** No source id: the key is a time/content fingerprint. */
    IDENTITY_FROM_FINGERPRINT,
    /** The source epoch time and its text time disagree; the epoch time was used. */
    TIMESTAMP_DISAGREEMENT,
    /** A local time fell in a daylight-saving overlap; the earlier offset was used. */
    AMBIGUOUS_LOCAL_TIME,
    /** Valid but outside the range most CGM sensors report. Kept and counted, never dropped. */
    OUTSIDE_TYPICAL_SENSOR_RANGE,
    /** The value was converted from mmol/L. */
    CONVERTED_FROM_MMOL,
    /** The source direction label is not a known trend; the label is kept, the trend is empty. */
    UNRECOGNIZED_TREND,
    /** Evidence pointed to both automatic and manual initiation; stored as UNKNOWN. */
    CONFLICTING_INITIATION_EVIDENCE,
    /**
     * The source marked this record deleted (Nightscout soft delete, {@code isValid = false}). The record is kept as
     * history, with the content the source last had, and never counts. A later undelete revision clears it.
     */
    DELETED_AT_SOURCE,

    // ---- merge ----
    /** The same record arrived with different content and no newer modification time; the stored content was kept. */
    REVISION_CONFLICT,
    /**
     * A newer revision of this record moved to another 6-hour bucket (its time changed). This copy is kept as revision
     * history and never counts; the active copy lives in the bucket of its new time.
     */
    SUPERSEDED_BY_REVISION,

    // ---- derived from the bucket ----
    /**
     * Same source, same second, same content as another record and nothing that proves them distinct (glucose: a
     * sensor gives one value per moment; treatments: no source ids). Only the record with the lowest key counts.
     */
    POSSIBLE_DUPLICATE,
    /** Same source, same second, different values: none of them counts. */
    CONFLICTING_VALUES_AT_SAME_TIME,
    /** Another event of the same type has the same time but its own source id: a distinct event, still counted. */
    SAME_TIME_DISTINCT_EVENT,
    /** Fingerprinted events of the same type and time with different content: identity unknown, none counts. */
    AMBIGUOUS_IDENTITY;

    public static final Set<QualityFlag> DERIVED = EnumSet.of(POSSIBLE_DUPLICATE, CONFLICTING_VALUES_AT_SAME_TIME,
            SAME_TIME_DISTINCT_EVENT, AMBIGUOUS_IDENTITY);

    /** Flags that describe the record's state in storage rather than its content. */
    public static final Set<QualityFlag> MERGE_STATE = EnumSet.of(REVISION_CONFLICT, SUPERSEDED_BY_REVISION);

    public static final Set<QualityFlag> EXCLUDING = EnumSet.of(DELETED_AT_SOURCE, REVISION_CONFLICT,
            SUPERSEDED_BY_REVISION, POSSIBLE_DUPLICATE,
            CONFLICTING_VALUES_AT_SAME_TIME, AMBIGUOUS_IDENTITY);
}
