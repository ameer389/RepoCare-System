package com.repocare.backend.firebase.repository;

import com.repocare.backend.report.extraction.ExtractionSource;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MedicalReportExtractionMutation {

    private final Map<String, Object> updates;

    private MedicalReportExtractionMutation(Map<String, Object> updates) {
        this.updates = Collections.unmodifiableMap(new LinkedHashMap<>(updates));
    }

    static Map<String, Object> updates(MedicalReportExtractionMutation mutation) {
        return mutation.updates;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, Object> updates = new LinkedHashMap<>();

        public Builder rawExtractedText(String rawExtractedText) {
            updates.put("rawExtractedText", rawExtractedText);
            return this;
        }

        public Builder extractionSource(ExtractionSource extractionSource) {
            updates.put("extractionSource", extractionSource == null ? null : extractionSource.name());
            return this;
        }

        public Builder ocrProvider(String ocrProvider) {
            updates.put("ocrProvider", ocrProvider);
            return this;
        }

        public Builder ocrProviderVersion(String ocrProviderVersion) {
            updates.put("ocrProviderVersion", ocrProviderVersion);
            return this;
        }

        public Builder extractionVersion(String extractionVersion) {
            updates.put("extractionVersion", extractionVersion);
            return this;
        }

        public Builder updatedAt(Instant updatedAt) {
            updates.put("updatedAt", updatedAt);
            return this;
        }

        public MedicalReportExtractionMutation build() {
            if (updates.isEmpty()) {
                throw new IllegalArgumentException("Medical report extraction mutation must contain at least one update.");
            }
            return new MedicalReportExtractionMutation(updates);
        }
    }
}
