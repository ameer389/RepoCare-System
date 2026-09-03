package com.repocare.backend.firebase.document;

import java.util.Optional;

public enum ReportExpectationType {
    CBC,
    LFT,
    KFT,
    LIPID_PROFILE,
    BLOOD_GLUCOSE,
    MIXED;

    public static Optional<ReportExpectationType> fromFirestoreValue(Object value) {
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
