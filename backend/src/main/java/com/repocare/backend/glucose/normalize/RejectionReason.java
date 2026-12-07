package com.repocare.backend.glucose.normalize;

/** Why a source record was not accepted. Rejected records are counted, never stored. */
public enum RejectionReason {
    MISSING_RECORD,
    MISSING_VALUE,
    NON_FINITE_VALUE,
    NEGATIVE_VALUE,
    /** A small integer that CGM uploaders use as a device status / error code, not a measurement. */
    DEVICE_ERROR_CODE,
    BELOW_MEASURABLE_RANGE,
    ABOVE_MEASURABLE_RANGE,
    MISSING_UNIT,
    UNSUPPORTED_UNIT,
    MISSING_TIMESTAMP,
    MALFORMED_TIMESTAMP,
    /** Text without an offset and no time zone to read it in. */
    MISSING_TIMEZONE,
    UNKNOWN_TIMEZONE,
    /** A local time skipped by a daylight-saving change. */
    NONEXISTENT_LOCAL_TIME,
    TIMESTAMP_TOO_OLD,
    TIMESTAMP_IN_FUTURE,
    MISSING_TREATMENT_TYPE,
    /** A carbohydrate entry without a carbohydrate amount. */
    MISSING_CARBS,
    /** A bolus without an insulin amount. */
    MISSING_INSULIN,
    AMOUNT_OUT_OF_RANGE,
    /** A programmed amount without a delivered amount beside it. */
    INVALID_PROGRAMMED_INSULIN,
    /** A source text field (id, label, time text, zone, provenance, evidence) is longer than RepoCare stores. */
    FIELD_TOO_LONG,
    /** The 6-hour bucket already holds the maximum number of records or bytes. */
    BUCKET_CAPACITY
}
