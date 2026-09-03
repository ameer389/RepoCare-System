package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.report.extraction.ExtractionSource;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MedicalReportExtractionMutationTests {

    @Test
    void permitsNullableProviderMetadataAndCarriesKeysToClearStaleValues() {
        MedicalReportExtractionMutation mutation = MedicalReportExtractionMutation.builder()
                .rawExtractedText("raw extracted text")
                .extractionSource(ExtractionSource.OCR)
                .ocrProvider(null)
                .ocrProviderVersion(null)
                .extractionVersion("medical-reports-extraction-v1")
                .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                .build();

        Map<String, Object> updates = MedicalReportExtractionMutation.updates(mutation);

        assertThat(updates).containsKeys("ocrProvider", "ocrProviderVersion");
        assertThat(updates).containsEntry("ocrProvider", null);
        assertThat(updates).containsEntry("ocrProviderVersion", null);
    }

    @Test
    void defensivelyCopiesAndExposesUnmodifiableUpdates() {
        MedicalReportExtractionMutation.Builder builder = MedicalReportExtractionMutation.builder()
                .rawExtractedText("raw extracted text")
                .extractionSource(ExtractionSource.OCR)
                .ocrProvider(null)
                .ocrProviderVersion(null)
                .extractionVersion("medical-reports-extraction-v1")
                .updatedAt(Instant.parse("2026-06-21T10:05:00Z"));
        MedicalReportExtractionMutation mutation = builder.build();

        builder.ocrProvider("later-provider");

        Map<String, Object> updates = MedicalReportExtractionMutation.updates(mutation);
        assertThat(updates).containsEntry("ocrProvider", null);
        assertThatThrownBy(() -> updates.put("ocrProvider", "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
