package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

final class FirestoreDocumentMapper {

    private FirestoreDocumentMapper() {
    }

    static Instant toInstant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
        }
        if (value instanceof String stringValue && !stringValue.isBlank()) {
            return Instant.parse(stringValue);
        }
        return null;
    }

    static LocalDate toLocalDate(Object value) {
        if (value instanceof String stringValue && !stringValue.isBlank()) {
            return LocalDate.parse(stringValue);
        }
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos())
                    .atOffset(java.time.ZoneOffset.UTC)
                    .toLocalDate();
        }
        return null;
    }

    static Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return null;
    }

    static Integer toInteger(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        return null;
    }

    static String toStringValue(Object value) {
        if (value == null) {
            return null;
        }
        return value.toString();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> toMapList(Object value) {
        if (value instanceof List<?> values) {
            return values.stream()
                    .filter(Map.class::isInstance)
                    .map(item -> (Map<String, Object>) item)
                    .toList();
        }
        return List.of();
    }
}
