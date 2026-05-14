package com.repocare.backend.hardware.events;

public class SensorReadingReceived extends BaseSensorEvent {
    private final String readingId;

    public SensorReadingReceived(String deviceId, String readingId) {
        super(deviceId);
        this.readingId = readingId;
    }

    @Override
    public String eventName() {
        return "SensorReadingReceived";
    }

    public String getReadingId() {
        return readingId;
    }
}
