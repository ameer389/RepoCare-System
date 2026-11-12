package com.repocare.backend.sensor.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * DTOs for the provider-agnostic health-data read endpoints ({@code /api/v1/sensor-readings/daily|samples|sessions}).
 */
public final class HealthDataResponses {

    private HealthDataResponses() {
    }

    public record DailyMetricResponse(
            String metric,
            LocalDate date,
            Double value,
            String unit,
            Map<String, Double> values,
            Map<String, String> labels,
            String source,
            String origin
    ) {
    }

    public record GetDailyMetricsResponse(List<DailyMetricResponse> metrics) {
    }

    public record HealthSampleResponse(Instant time, Double value, Long durationSeconds, String origin) {
    }

    public record HealthSampleSummaryResponse(
            Instant start,
            Instant end,
            long count,
            Double min,
            Double max,
            Double avg,
            Double sum,
            String origin
    ) {
    }

    /**
     * @param resolution {@code raw} (individual samples, ≤ 24 h) or {@code summary} (one entry per stored bucket,
     *                   ≤ 31 days)
     */
    public record GetHealthSamplesResponse(
            String dataType,
            String unit,
            String source,
            String resolution,
            List<HealthSampleResponse> samples,
            List<HealthSampleSummaryResponse> summaries
    ) {
    }

    public record SessionStageResponse(String stage, long startOffsetSeconds, long durationSeconds) {
    }

    public record HealthSessionResponse(
            String sessionType,
            Instant startTime,
            Instant endTime,
            Double durationMinutes,
            Map<String, Double> summary,
            Map<String, String> labels,
            List<SessionStageResponse> stages,
            String source,
            String origin
    ) {
    }

    public record GetHealthSessionsResponse(List<HealthSessionResponse> sessions) {
    }
}
