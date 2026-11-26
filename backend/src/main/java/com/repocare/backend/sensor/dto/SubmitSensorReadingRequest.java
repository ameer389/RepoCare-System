package com.repocare.backend.sensor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

public record SubmitSensorReadingRequest(
        @NotBlank(message = "Device ID is required.") String deviceId,
        @NotBlank(message = "Reading type is required.") String readingType,
        @NotNull(message = "Value is required.") Double value,
        @NotBlank(message = "Unit is required.") String unit,
        @NotNull(message = "Recorded timestamp is required.") Instant recordedAt,
        @NotBlank(message = "Source is required.") String source,
        // Optional client key that makes a resend safe (SD-1). Format rules are checked by SensorReadingService.
        String clientReadingId
) {
    /** Without {@code clientReadingId}: every submission is a new reading. */
    public SubmitSensorReadingRequest(String deviceId, String readingType, Double value, String unit,
            Instant recordedAt, String source) {
        this(deviceId, readingType, value, unit, recordedAt, source, null);
    }
}
