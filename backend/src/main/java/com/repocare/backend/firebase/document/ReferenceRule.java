package com.repocare.backend.firebase.document;

import java.util.Optional;

public enum ReferenceRule {
    RANGE,
    LT,
    LTE,
    GT,
    GTE,
    NONE;

    public static Optional<ReferenceRule> fromFirestoreValue(Object value) {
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
