package com.repocare.backend.glucose.model;

/** How a glucose value was measured. */
public enum MeasurementType {
    /** Continuous glucose monitor (sensor) reading. */
    CGM,
    /** Blood glucose meter (finger-stick) reading. */
    METER,
    UNKNOWN
}
