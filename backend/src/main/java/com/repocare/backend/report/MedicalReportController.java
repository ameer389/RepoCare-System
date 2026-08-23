package com.repocare.backend.report;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class MedicalReportController {

    private final MedicalReportService medicalReportService;

    public MedicalReportController(MedicalReportService medicalReportService) {
        this.medicalReportService = medicalReportService;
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
}
