package com.repocare.backend.insight.dto;

import java.time.Instant;
import java.util.List;

public record ReportInsightResponse(
        String insightId,
        String reportId,
        String language,
        String summary,
        List<BiomarkerExplanationResponse> biomarkerExplanations,
        List<AbnormalFindingResponse> abnormalFindings,
        String recommendedFollowUp,
        String sourceAttribution,
        String knowledgeVersion,
        Instant generatedAt,
        Instant updatedAt
) {
    public ReportInsightResponse {
        biomarkerExplanations = List.copyOf(biomarkerExplanations);
        abnormalFindings = List.copyOf(abnormalFindings);
    }
}
