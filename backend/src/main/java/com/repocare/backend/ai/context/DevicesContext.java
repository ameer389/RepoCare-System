package com.repocare.backend.ai.context;

import java.util.List;

public record DevicesContext(
        List<DeviceContext> devices
) {
}
