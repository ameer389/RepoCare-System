package com.repocare.backend.insight;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportInsightController {

    private final ReportInsightService reportInsightService;

    public ReportInsightController(ReportInsightService reportInsightService) {
        this.reportInsightService = reportInsightService;
    }

    @GetMapping("/{reportId}/insight")
    ResponseEntity<ApiResponse<ReportInsightResponse>> getInsight(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String reportId,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Report insight retrieved successfully.",
                reportInsightService.getInsight(principal, reportId, InsightLanguage.fromAcceptLanguage(acceptLanguage))));
    }
}
