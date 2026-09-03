package com.repocare.backend.firebase.document;

import java.util.Optional;

public enum ReferenceSource {
    REPORT,
    TRUSTED_FALLBACK,
    NONE;

    public static Optional<ReferenceSource> fromFirestoreValue(Object value) {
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
