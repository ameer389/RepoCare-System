package com.repocare.backend.report;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.report.dto.RetryMedicalReportResponse;
import com.repocare.backend.report.dto.UploadMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.util.StringUtils;

@RestController
@RequestMapping("/api/v1/reports")
public class MedicalReportController {

    private final MedicalReportService medicalReportService;

    public MedicalReportController(MedicalReportService medicalReportService) {
        this.medicalReportService = medicalReportService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ApiResponse<UploadMedicalReportResponse>> uploadReport(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(name = "file", required = false) List<MultipartFile> files,
            @RequestParam(name = "reportType", required = false) String reportType,
            @RequestParam(name = "reportName", required = false) String reportName,
            @RequestParam(name = "reportDate", required = false) String reportDate
    ) {
        return ResponseEntity.status(201).body(ApiResponse.success(
                "Medical report uploaded successfully.",
                medicalReportService.uploadReport(principal, files, reportType, reportName, reportDate)));
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetMedicalReportsResponse>> getReports(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Medical reports retrieved successfully.",
                medicalReportService.getReports(principal)));
    }

    @GetMapping("/{reportId}")
    ResponseEntity<ApiResponse<GetMedicalReportResponse>> getReport(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String reportId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Medical report retrieved successfully.",
                medicalReportService.getReport(principal, reportId)));
    }

    @GetMapping("/{reportId}/file")
    ResponseEntity<byte[]> getReportFile(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String reportId
    ) {
        StoredReportFile file = medicalReportService.getReportFile(principal, reportId);
        return ResponseEntity.ok()
                .contentType(StringUtils.hasText(file.contentType())
                        ? MediaType.parseMediaType(file.contentType())
                        : MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(file.fileName()))
                .body(file.content());
    }

    @PostMapping("/{reportId}/retry")
    ResponseEntity<ApiResponse<RetryMedicalReportResponse>> retryReport(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String reportId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Medical report processing restarted successfully.",
                medicalReportService.retryReport(principal, reportId)));
    }

    @DeleteMapping("/{reportId}")
    ResponseEntity<ApiResponse<Void>> deleteReport(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String reportId
    ) {
        medicalReportService.deleteReport(principal, reportId);
        return ResponseEntity.ok(ApiResponse.success("Medical report deleted successfully.", null));
    }

    private String contentDisposition(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return ContentDisposition.attachment().build().toString();
        }
        return ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build()
                .toString();
    }
}
