package com.repocare.backend.ai.context;

import java.util.List;

public record SensorReadingsContext(
        List<SensorReadingContext> readings
) {
}
