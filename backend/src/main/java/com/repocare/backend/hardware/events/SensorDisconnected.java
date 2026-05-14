package com.repocare.backend.hardware.events;

public class SensorDisconnected extends BaseSensorEvent {
    public SensorDisconnected(String deviceId) {
        super(deviceId);
    }

    @Override
    public String eventName() {
        return "SensorDisconnected";
    }
}
