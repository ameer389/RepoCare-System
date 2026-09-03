package com.repocare.backend.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.AbnormalFindingDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReportInsightDocument;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.ReportInsightReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReportInsightServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final MedicalReportReadRepository reportRepository = mock(MedicalReportReadRepository.class);
    private final ReportInsightReadRepository insightRepository = mock(ReportInsightReadRepository.class);
    private final ReportInsightService service = new ReportInsightService(reportRepository, insightRepository);

    @Test
    void getInsightRequiresOwnedReportAndOwnedLinkedInsight() {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(report()));
        when(insightRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(insight("rep-1")));

        var response = service.getInsight(PRINCIPAL, "rep-1");

        assertThat(response.reportId()).isEqualTo("rep-1");
        assertThat(response.abnormalFindings()).hasSize(1);
        verify(reportRepository).findByUidAndReportId("uid-123", "rep-1");
        verify(insightRepository).findByUidAndReportId("uid-123", "rep-1");
    }

    @Test
    void getInsightDoesNotReadInsightWhenReportIsNotOwnedByUid() {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getInsight(PRINCIPAL, "rep-1"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");
        verifyNoInteractions(insightRepository);
    }

    @Test
    void getInsightReturnsUnavailableWhenInsightIsMissingOrNotLinkedToRequestedReport() {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(report()));
        when(insightRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(insight("rep-2")));

        assertThatThrownBy(() -> service.getInsight(PRINCIPAL, "rep-1"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Report insight is not available for this report.");
    }

    private MedicalReportDocument report() {
        return new MedicalReportDocument(
                "doc",
                "uid-123",
                "rep-1",
                "CBC",
                ReportExpectationType.CBC,
                List.of(DetectedReportType.CBC),
                "COMPLETED",
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T13:25:11Z"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                Instant.parse("2026-06-20T13:25:11Z"),
                Instant.parse("2026-06-20T13:25:11Z"));
    }

    private ReportInsightDocument insight(String reportId) {
        return new ReportInsightDocument(
                "doc",
                "uid-123",
                "insight-1",
                reportId,
                "Summary",
                List.of(new AbnormalFindingDocument("GLUCOSE", "Glucose", "HIGH", "Needs attention.")),
                "Review with a healthcare professional if concerned.",
                "MEDIUM",
                Instant.parse("2026-07-04T12:30:00Z"),
                Instant.parse("2026-07-04T12:30:00Z"));
    }
}
