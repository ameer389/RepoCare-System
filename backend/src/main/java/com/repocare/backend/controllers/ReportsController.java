package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import com.repocare.backend.dto.ReportInsightResponse;
import com.repocare.backend.services.ReportAnalysisService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportsController {
    private final ReportAnalysisService reportAnalysisService;

    public ReportsController(ReportAnalysisService reportAnalysisService) {
        this.reportAnalysisService = reportAnalysisService;
    }

    @PostMapping("/analyze")
    public ApiResponse<ReportInsightResponse> analyze() {
        return ApiResponse.success(reportAnalysisService.analyzeUploadedReport());
    }
}

