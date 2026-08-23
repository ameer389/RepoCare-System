package com.repocare.backend.insight.dto;

import java.time.Instant;
import java.util.List;

public record ReportInsightResponse(
        String insightId,
        String reportId,
        String summary,
        List<AbnormalFindingResponse> abnormalFindings,
        String recommendedFollowUp,
        String riskLevel,
        Instant generatedAt,
        Instant updatedAt
) {
}
