package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MedicalReportProcessingMutation {

    private static final Set<String> FINAL_STATUSES = Set.of("COMPLETED", "FAILED", "UNSUPPORTED");

    private final Map<String, Object> updates;

    private MedicalReportProcessingMutation(Map<String, Object> updates) {
        this.updates = Map.copyOf(updates);
    }

    static Map<String, Object> updates(MedicalReportProcessingMutation mutation) {
        return mutation.updates;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, Object> updates = new LinkedHashMap<>();

        public Builder status(String status) {
            if (!FINAL_STATUSES.contains(status)) {
                throw new IllegalArgumentException("Final processing status must be COMPLETED, FAILED, or UNSUPPORTED.");
            }
            updates.put("status", status);
            return this;
        }

        public Builder processedAt(Instant processedAt) {
            updates.put("processedAt", processedAt);
            return this;
        }

        public Builder rawExtractedText(String rawExtractedText) {
            updates.put("rawExtractedText", rawExtractedText);
            return this;
        }

        public Builder extractionSource(String extractionSource) {
            updates.put("extractionSource", extractionSource);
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

        public Builder detectedReportTypes(List<DetectedReportType> detectedReportTypes) {
            updates.put("detectedReportTypes", detectedReportTypes == null ? List.of() : List.copyOf(detectedReportTypes));
            return this;
        }

        public Builder biomarkers(List<BiomarkerDocument> biomarkers) {
            updates.put("biomarkers", biomarkers == null ? List.of() : List.copyOf(biomarkers));
            return this;
        }

        public Builder updatedAt(Instant updatedAt) {
            updates.put("updatedAt", updatedAt);
            return this;
        }

        public MedicalReportProcessingMutation build() {
            if (updates.isEmpty()) {
                throw new IllegalArgumentException("Medical report processing mutation must contain at least one update.");
            }
            return new MedicalReportProcessingMutation(updates);
        }
    }
}
