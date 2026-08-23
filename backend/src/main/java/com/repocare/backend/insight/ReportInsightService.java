package com.repocare.backend.insight;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ReportInsightDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.ReportInsightReadRepository;
import com.repocare.backend.insight.dto.AbnormalFindingResponse;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ReportInsightService {

    private final MedicalReportReadRepository medicalReportReadRepository;
    private final ReportInsightReadRepository reportInsightReadRepository;

    public ReportInsightService(
            MedicalReportReadRepository medicalReportReadRepository,
            ReportInsightReadRepository reportInsightReadRepository
    ) {
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.reportInsightReadRepository = reportInsightReadRepository;
    }

    public ReportInsightResponse getInsight(AuthenticatedFirebasePrincipal principal, String reportId) {
        medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        ReportInsightDocument insight = reportInsightReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .filter(document -> reportId.equals(document.reportId()))
                .orElseThrow(() -> new ResourceNotFoundException("Report insight is not available for this report."));
        return new ReportInsightResponse(
                insight.insightId(),
                insight.reportId(),
                insight.summary(),
                insight.abnormalFindings() == null ? List.of() : insight.abnormalFindings().stream()
                        .map(finding -> new AbnormalFindingResponse(
                                finding.biomarkerCode(),
                                finding.displayName(),
                                finding.flag(),
                                finding.message()))
                        .toList(),
                insight.recommendedFollowUp(),
                insight.riskLevel(),
                insight.generatedAt(),
                insight.updatedAt());
    }
}
