package com.repocare.backend.sensor;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetDailyMetricsResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetHealthSamplesResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetHealthSessionsResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provider-agnostic health-data reads (design §10). Separate from {@link SensorReadingController}, whose endpoints are
 * unchanged. Registered only while the Google Health integration is enabled (its only data source today).
 */
@RestController
@RequestMapping("/api/v1/sensor-readings")
@ConditionalOnProperty(prefix = "repocare.google-health", name = "enabled", havingValue = "true")
public class HealthDataController {

    private final HealthDataReadService readService;

    public HealthDataController(DailyMetricRepository dailyRepository, HealthSampleRepository sampleRepository,
            HealthSessionRepository sessionRepository) {
        this.readService = new HealthDataReadService(dailyRepository, sampleRepository, sessionRepository,
                Clock.systemUTC());
    }

    @GetMapping("/daily")
    ResponseEntity<ApiResponse<GetDailyMetricsResponse>> daily(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String metric,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String origin
    ) {
        return ResponseEntity.ok(ApiResponse.success("Daily health metrics retrieved successfully.",
                readService.daily(principal, metric, from, to, source, origin)));
    }

    @GetMapping("/samples")
    ResponseEntity<ApiResponse<GetHealthSamplesResponse>> samples(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String dataType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String resolution
    ) {
        return ResponseEntity.ok(ApiResponse.success("Health samples retrieved successfully.",
                readService.samples(principal, dataType, from, to, source, origin, resolution)));
    }

    @GetMapping("/sessions")
    ResponseEntity<ApiResponse<GetHealthSessionsResponse>> sessions(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String source
    ) {
        return ResponseEntity.ok(ApiResponse.success("Health sessions retrieved successfully.",
                readService.sessions(principal, type, from, to, source)));
    }
}
