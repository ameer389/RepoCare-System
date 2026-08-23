package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

public record ReportInsightDocument(
        String firestoreDocumentId,
        String uid,
        String insightId,
        String reportId,
        String summary,
        List<AbnormalFindingDocument> abnormalFindings,
        String recommendedFollowUp,
        String riskLevel,
        Instant generatedAt,
        Instant updatedAt
) {
}
