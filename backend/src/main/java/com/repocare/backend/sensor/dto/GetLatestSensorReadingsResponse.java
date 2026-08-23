package com.repocare.backend.sensor.dto;

import java.util.List;

public record GetLatestSensorReadingsResponse(
        List<SensorReadingResponse> latestReadings
) {
}
