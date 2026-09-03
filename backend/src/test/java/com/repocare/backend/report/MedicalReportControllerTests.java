package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.report.dto.UploadMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

class MedicalReportControllerTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final MedicalReportService medicalReportService = mock(MedicalReportService.class);
    private final MedicalReportController controller = new MedicalReportController(medicalReportService);

    @Test
    void uploadReportReturnsCreatedContractResponseWithoutStoragePath() {
        MockMultipartFile file = new MockMultipartFile("file", "cbc.pdf", "application/pdf", "pdf".getBytes());
        when(medicalReportService.uploadReport(PRINCIPAL, List.of(file), "CBC", "Annual CBC", "2026-06-20"))
                .thenReturn(new UploadMedicalReportResponse("rep-123", "PROCESSING"));

        ResponseEntity<ApiResponse<UploadMedicalReportResponse>> response =
                controller.uploadReport(PRINCIPAL, List.of(file), "CBC", "Annual CBC", "2026-06-20");

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isTrue();
        assertThat(response.getBody().message()).isEqualTo("Medical report uploaded successfully.");
        assertThat(response.getBody().data().reportId()).isEqualTo("rep-123");
        assertThat(response.getBody().data().status()).isEqualTo("PROCESSING");
        assertThat(recordFields(response.getBody().data().getClass())).doesNotContain("storagePath", "bucketName");
        verify(medicalReportService).uploadReport(PRINCIPAL, List.of(file), "CBC", "Annual CBC", "2026-06-20");
    }

    @Test
    void getReportFileReturnsOriginalContentWithContentTypeAndSafeFilename() {
        when(medicalReportService.getReportFile(PRINCIPAL, "rep-123"))
                .thenReturn(new StoredReportFile("users/uid-123/reports/rep-123/original", "cbc.pdf", "application/pdf", "pdf".getBytes()));

        ResponseEntity<byte[]> response = controller.getReportFile(PRINCIPAL, "rep-123");

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getHeaders().getContentType().toString()).isEqualTo("application/pdf");
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("cbc.pdf");
        assertThat(response.getBody()).containsExactly("pdf".getBytes());
        verify(medicalReportService).getReportFile(PRINCIPAL, "rep-123");
    }

    @Test
    void deleteReportReturnsSuccessEnvelope() {
        ResponseEntity<ApiResponse<Void>> response = controller.deleteReport(PRINCIPAL, "rep-123");

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isTrue();
        assertThat(response.getBody().message()).isEqualTo("Medical report deleted successfully.");
        assertThat(response.getBody().data()).isNull();
        verify(medicalReportService).deleteReport(PRINCIPAL, "rep-123");
    }

    private List<String> recordFields(Class<?> recordClass) {
        return java.util.Arrays.stream(recordClass.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();
    }
}
