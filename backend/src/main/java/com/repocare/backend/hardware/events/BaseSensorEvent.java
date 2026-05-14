package com.repocare.backend.hardware.events;

import java.time.Instant;

public abstract class BaseSensorEvent implements SensorEvent {
    private final String deviceId;
    private final Instant occurredAt;

    protected BaseSensorEvent(String deviceId) {
        this.deviceId = deviceId;
        this.occurredAt = Instant.now();
    }

    @Override
    public String deviceId() {
        return deviceId;
    }

    @Override
    public Instant occurredAt() {
        return occurredAt;
    }
}
