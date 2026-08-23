package com.repocare.backend.device.dto;

import java.util.List;

public record GetDevicesResponse(
        List<DeviceResponse> devices
) {
}
