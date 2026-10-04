package com.repocare.backend.ai.context;

import java.util.List;

public record ReportInsightContext(
        String reportId,
        String summary,
        List<AbnormalFindingContext> abnormalFindings,
        String recommendedFollowUp,
        String riskLevel
) {
}
