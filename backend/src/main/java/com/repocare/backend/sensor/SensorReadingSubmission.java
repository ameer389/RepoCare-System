package com.repocare.backend.sensor;

import com.repocare.backend.sensor.dto.SensorReadingResponse;

/**
 * Result of {@code POST /api/v1/sensor-readings}: the reading, and whether it was created now ({@code 201}) or was
 * already stored under the same {@code clientReadingId} ({@code 200}, SD-1).
 */
public record SensorReadingSubmission(SensorReadingResponse reading, boolean created) {
}
