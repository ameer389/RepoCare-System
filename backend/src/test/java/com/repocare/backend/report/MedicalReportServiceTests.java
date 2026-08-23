package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MedicalReportServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final MedicalReportReadRepository repository = mock(MedicalReportReadRepository.class);
    private final MedicalReportService service = new MedicalReportService(repository);

    @Test
    void getReportsPassesAuthenticatedUidAndReturnsSummaryDtosOnly() {
        when(repository.findByUidOrderByUploadedAtDesc("uid-123"))
                .thenReturn(List.of(report("rep-1", "CBC", "COMPLETED")));

        GetMedicalReportsResponse response = service.getReports(PRINCIPAL);

        assertThat(response.reports()).hasSize(1);
        assertThat(response.reports().get(0).reportId()).isEqualTo("rep-1");
        assertThat(recordFields(response.reports().get(0).getClass())).doesNotContain("biomarkers", "rawOcrText", "storagePath");
        verify(repository).findByUidOrderByUploadedAtDesc("uid-123");
    }

    @Test
    void getReportMapsAllowedBiomarkerFieldsInDisplayOrder() {
        MedicalReportDocument report = new MedicalReportDocument(
                "doc-1",
                "uid-123",
                "rep-1",
                "Annual CBC",
                "CBC",
                "COMPLETED",
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T13:25:11Z"),
                Instant.parse("2026-06-20T13:26:05Z"),
                List.of(
                        new BiomarkerDocument("Glucose", "GLUCOSE", 104.0, "mg/dL", 70.0, 99.0, "HIGH", 2),
                        new BiomarkerDocument("Hemoglobin", "HGB", 14.2, "g/dL", 13.0, 17.0, "NORMAL", 1)));
        when(repository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));

        GetMedicalReportResponse response = service.getReport(PRINCIPAL, "rep-1");

        assertThat(response.reportId()).isEqualTo("rep-1");
        assertThat(response.biomarkers()).extracting("code").containsExactly("HGB", "GLUCOSE");
        assertThat(recordFields(response.getClass())).doesNotContain("rawOcrText", "storagePath", "extractionVersion");
        assertThat(recordFields(response.biomarkers().get(0).getClass())).doesNotContain("order");
        verify(repository).findByUidAndReportId("uid-123", "rep-1");
    }

    @Test
    void getReportReturnsNotFoundWhenRepositoryFindsNothingForUid() {
        when(repository.findByUidAndReportId("uid-123", "other-report")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getReport(PRINCIPAL, "other-report"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");
    }

    private MedicalReportDocument report(String reportId, String reportType, String status) {
        return new MedicalReportDocument(
                reportId,
                "uid-123",
                reportId,
                "Report",
                reportType,
                status,
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T13:25:11Z"),
                null,
                List.of());
    }

    private List<String> recordFields(Class<?> recordClass) {
        return Arrays.stream(recordClass.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }
}
