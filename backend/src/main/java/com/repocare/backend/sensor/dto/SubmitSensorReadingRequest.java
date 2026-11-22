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
        @NotBlank(message = "Source is required.") String source
) {
}
