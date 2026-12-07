package com.repocare.backend.glucose.normalize;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import java.util.List;

/**
 * Fixed length limits on source text, so every canonical record has a bounded size and a 6-hour bucket can never
 * approach Firestore's 1 MiB document limit through long strings. Over-long fields reject the record
 * ({@link RejectionReason#FIELD_TOO_LONG}); nothing is truncated, because a cut identifier would be a different one.
 * Real Nightscout and CareLink values are far shorter (identifiers about 24-36 characters).
 */
final class SourceFieldLimits {

    static final int MAX_SOURCE_ID = 128;
    static final int MAX_LABEL = 64;
    static final int MAX_TIME_TEXT = 64;
    static final int MAX_TIME_ZONE = 64;
    static final int MAX_PROVENANCE = 128;
    static final int MAX_EVIDENCE_ITEMS = 16;
    static final int MAX_EVIDENCE_TEXT = 128;

    private SourceFieldLimits() {
    }

    static boolean common(String sourceRecordId, SourceTimestamp timestamp, DataProvenance provenance) {
        return fits(sourceRecordId, MAX_SOURCE_ID)
                && (timestamp == null || (fits(timestamp.text(), MAX_TIME_TEXT)
                        && fits(timestamp.timeZone(), MAX_TIME_ZONE)))
                && (provenance == null || (fits(provenance.platform(), MAX_PROVENANCE)
                        && fits(provenance.deviceDisplayName(), MAX_PROVENANCE)
                        && fits(provenance.recordingMethod(), MAX_PROVENANCE)));
    }

    static boolean evidence(List<ClassificationEvidence> evidence) {
        return evidence.size() <= MAX_EVIDENCE_ITEMS && evidence.stream()
                .allMatch(item -> fits(item.field(), MAX_EVIDENCE_TEXT) && fits(item.value(), MAX_EVIDENCE_TEXT));
    }

    static boolean fits(String value, int max) {
        return value == null || value.length() <= max;
    }
}
