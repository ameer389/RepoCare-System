package com.repocare.backend.hardware.events;

import java.time.Instant;

public interface SensorEvent {
    String eventName();

    String deviceId();

    Instant occurredAt();
}
