package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record MedicalReportDocument(
        String firestoreDocumentId,
        String uid,
        String reportId,
        String reportName,
        String reportType,
        String status,
        LocalDate reportDate,
        Instant uploadedAt,
        Instant processedAt,
        List<BiomarkerDocument> biomarkers
) {
}
