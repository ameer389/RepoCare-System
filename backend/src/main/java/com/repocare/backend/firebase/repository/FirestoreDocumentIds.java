package com.repocare.backend.firebase.repository;

import java.nio.charset.StandardCharsets;

/** Checks whether a caller-supplied identifier can be used as a single Firestore document ID. */
public final class FirestoreDocumentIds {

    private static final int MAX_DOCUMENT_ID_BYTES = 1500;

    private FirestoreDocumentIds() {
    }

    /**
     * True when the value names exactly one document of a collection: not blank, no path separator, not "." or "..",
     * not a reserved __name__ form, and within the byte limit. Anything else is never passed to document(...), because
     * a separator would address a different path.
     */
    public static boolean isDirectDocumentId(String value) {
        return value != null
                && !value.isBlank()
                && value.indexOf('/') < 0
                && !".".equals(value)
                && !"..".equals(value)
                && !(value.startsWith("__") && value.endsWith("__"))
                && value.getBytes(StandardCharsets.UTF_8).length <= MAX_DOCUMENT_ID_BYTES;
    }
}
