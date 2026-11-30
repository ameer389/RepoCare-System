package com.repocare.backend.glucose.model;

import java.util.Objects;

/** One source field that informed a classification, for example {@code carelink.activationType=AUTOCORRECTION}. */
public record ClassificationEvidence(String field, String value) {

    public ClassificationEvidence {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(value, "value");
    }

    @Override
    public String toString() {
        return field + "=" + value;
    }
}
