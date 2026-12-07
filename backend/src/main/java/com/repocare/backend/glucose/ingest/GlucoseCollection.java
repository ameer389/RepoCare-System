package com.repocare.backend.glucose.ingest;

/** The two canonical collections a source feeds, each with its own synchronization checkpoint. */
public enum GlucoseCollection {
    READINGS("readings"),
    TREATMENTS("treatments");

    private final String field;

    GlucoseCollection(String field) {
        this.field = field;
    }

    /** Field name of this collection's state inside a {@code glucoseSources} document. */
    public String field() {
        return field;
    }
}
