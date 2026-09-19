package com.repocare.backend.trend;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trends")
public class TrendController {

    private final TrendService trendService;

    public TrendController(TrendService trendService) {
        this.trendService = trendService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetTrendsResponse>> getTrends(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer limit
    ) {
        GetTrendsResponse trends = trendService.getTrends(principal, category, from, to, limit);
        String message = trends.hasTrendData()
                ? "Trends retrieved successfully."
                : "No trend data is available yet.";
        return ResponseEntity.ok(ApiResponse.success(message, trends));
    }
}
