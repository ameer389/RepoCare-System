package com.repocare.backend.device.dto;

import jakarta.validation.constraints.NotBlank;

public record RegisterDeviceRequest(
        @NotBlank(message = "Device name is required.") String deviceName,
        @NotBlank(message = "Device type is required.") String deviceType,
        @NotBlank(message = "Connection source is required.") String connectionSource,
        String gatewayId
) {
}
