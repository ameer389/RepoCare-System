package com.repocare.backend.trend.dto;

import java.time.Instant;
import java.util.List;

public record GetTrendsResponse(
        List<TrendResponse> biomarkerTrends,
        List<TrendResponse> sensorTrends,
        TrendResponse healthScoreTrend,
        Instant generatedAt
) {
    public GetTrendsResponse {
        biomarkerTrends = biomarkerTrends == null ? List.of() : List.copyOf(biomarkerTrends);
        sensorTrends = sensorTrends == null ? List.of() : List.copyOf(sensorTrends);
    }

    public boolean hasTrendData() {
        return !biomarkerTrends.isEmpty() || !sensorTrends.isEmpty() || healthScoreTrend != null;
    }
}
