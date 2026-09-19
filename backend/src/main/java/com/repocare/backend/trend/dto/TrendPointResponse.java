package com.repocare.backend.trend.dto;

import java.time.LocalDate;

public record TrendPointResponse(
        Double value,
        String unit,
        LocalDate recordedDate,
        String sourceType,
        String sourceId,
        String flag,
        String quality
) {
}
