package com.repocare.backend.firebase.document;

import java.util.Optional;

public enum ValueComparator {
    EQ,
    LT,
    LTE,
    GT,
    GTE;

    public static Optional<ValueComparator> fromFirestoreValue(Object value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.toString().trim()));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
