package com.repocare.backend.ai.embedding;

final class EmbeddingTextNormalizer {

    static final String FALLBACK_VALUE = "none";

    private EmbeddingTextNormalizer() {
    }

    static String requiredText(String value, String fieldName) {
        String normalized = normalize(value);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required.");
        }
        return normalized;
    }

    static String optionalText(String value) {
        String normalized = normalize(value);
        return normalized.isBlank() ? FALLBACK_VALUE : normalized;
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.strip().replaceAll("\\s+", " ");
    }
}
