package com.repocare.backend.glucose.analytics;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.CompareQuery;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.InvalidAnalyticsQueryException;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Deterministic glucose analytics of the authenticated user's own stored data (shared/api-contracts/glucose.md).
 * Read-only and computed on demand.
 */
@RestController
@RequestMapping("/api/v1/glucose")
public class GlucoseAnalyticsController {

    private final GlucoseAnalyticsService service;

    public GlucoseAnalyticsController(GlucoseAnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/analytics")
    ResponseEntity<ApiResponse<AnalyticsResponse>> analytics(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String days,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String timeZone,
            @RequestParam(required = false) String source
    ) {
        Query query = new Query(days(days), date(startDate), date(endDate), timeZone, source);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Glucose analytics computed successfully.",
                        service.analyze(principal.uid(), query)));
    }

    /**
     * Two equal-length periods of one logical source (docs/GLUCOSE_INTELLIGENCE_PHASE7.md §3). Without
     * {@code aStartDate}/{@code bStartDate}: the newest period against the one immediately before it.
     */
    @GetMapping("/analytics/compare")
    ResponseEntity<ApiResponse<PeriodComparisonResponse>> compare(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String days,
            @RequestParam(required = false) String aStartDate,
            @RequestParam(required = false) String bStartDate,
            @RequestParam(required = false) String timeZone,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String sourceId
    ) {
        CompareQuery query = new CompareQuery(days(days), date(aStartDate), date(bStartDate), timeZone, source,
                sourceId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Glucose periods compared successfully.",
                        service.compare(principal.uid(), query)));
    }

    @ExceptionHandler(InvalidAnalyticsQueryException.class)
    ResponseEntity<ApiResponse<Void>> invalid(InvalidAnalyticsQueryException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.failure(exception.getMessage(),
                List.of(new ApiError("glucose", exception.code()))));
    }

    private static Integer days(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException invalid) {
            throw new InvalidAnalyticsQueryException("INVALID_PRESET");
        }
    }

    private static LocalDate date(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException invalid) {
            throw new InvalidAnalyticsQueryException("INVALID_RANGE");
        }
    }
}
