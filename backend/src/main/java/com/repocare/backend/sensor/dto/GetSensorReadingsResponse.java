package com.repocare.backend.sensor.dto;

import java.util.List;

public record GetSensorReadingsResponse(
        List<SensorReadingResponse> readings
) {
}
