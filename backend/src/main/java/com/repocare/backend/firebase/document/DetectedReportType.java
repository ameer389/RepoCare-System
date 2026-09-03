package com.repocare.backend.firebase.document;

import java.util.Optional;

public enum DetectedReportType {
    CBC,
    LFT,
    KFT,
    LIPID_PROFILE,
    BLOOD_GLUCOSE;

    public static Optional<DetectedReportType> fromFirestoreValue(Object value) {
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
