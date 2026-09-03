package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record MedicalReportDocument(
        String firestoreDocumentId,
        String uid,
        String reportId,
        String reportName,
        ReportExpectationType selectedReportType,
        List<DetectedReportType> detectedReportTypes,
        String status,
        LocalDate reportDate,
        Instant uploadedAt,
        Instant processedAt,
        String fileName,
        String storagePath,
        String rawExtractedText,
        String extractionSource,
        String ocrProvider,
        String ocrProviderVersion,
        Integer processingAttempt,
        Instant processingStartedAt,
        String extractionVersion,
        List<BiomarkerDocument> biomarkers,
        Instant createdAt,
        Instant updatedAt
) {
    public MedicalReportDocument {
        detectedReportTypes = detectedReportTypes == null ? List.of() : List.copyOf(detectedReportTypes);
        biomarkers = biomarkers == null ? List.of() : List.copyOf(biomarkers);
    }
}
