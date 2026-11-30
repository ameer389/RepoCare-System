package com.repocare.backend.glucose.model;

/** Where canonical glucose data comes from. Each provider gets its own adapter in a later phase. */
public enum GlucoseProvider {
    NIGHTSCOUT,
    CARELINK_CSV
}
