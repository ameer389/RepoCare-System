package com.repocare.backend.trend.dto;

import java.util.List;

public record TrendResponse(
        String trendId,
        String category,
        String name,
        String code,
        String unit,
        String direction,
        List<TrendPointResponse> points,
        TrendSummaryResponse summary
) {
    public TrendResponse {
        points = points == null ? List.of() : List.copyOf(points);
    }
}
