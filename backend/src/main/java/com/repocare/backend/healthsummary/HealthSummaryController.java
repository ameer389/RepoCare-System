package com.repocare.backend.healthsummary;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health-summary")
public class HealthSummaryController {

    private final HealthSummaryService healthSummaryService;

    public HealthSummaryController(HealthSummaryService healthSummaryService) {
        this.healthSummaryService = healthSummaryService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetHealthSummaryResponse>> getHealthSummary(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Health summary retrieved successfully.",
                healthSummaryService.getHealthSummary(principal)));
    }
}
