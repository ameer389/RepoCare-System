package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Storage size of Firestore data, following Firestore's published size rules: a string is its UTF-8 bytes + 1,
 * numbers and timestamps 8, booleans and null 1, an array the sum of its values, a map the sum of its field names
 * (bytes + 1) and values, and a document its name plus fields plus 32. Firestore rejects documents over 1 MiB.
 */
final class FirestoreDocumentSizes {

    /** Firestore's maximum document size. */
    static final long MAX_DOCUMENT_BYTES = 1_048_576;

    private FirestoreDocumentSizes() {
    }

    static long value(Object value) {
        if (value == null || value instanceof Boolean) {
            return 1;
        }
        if (value instanceof Number || value instanceof Timestamp) {
            return 8;
        }
        if (value instanceof String text) {
            return text.getBytes(StandardCharsets.UTF_8).length + 1L;
        }
        if (value instanceof List<?> list) {
            long size = 0;
            for (Object item : list) {
                size += value(item);
            }
            return size;
        }
        if (value instanceof Map<?, ?> map) {
            long size = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                size += value(String.valueOf(entry.getKey())) + value(entry.getValue());
            }
            return size;
        }
        return 16;
    }

    /** Size of document {@code collection/documentId} holding {@code data}. */
    static long document(String collection, String documentId, Map<String, Object> data) {
        long name = value(collection) + value(documentId) + 16;
        return name + value(data) + 32;
    }
}
