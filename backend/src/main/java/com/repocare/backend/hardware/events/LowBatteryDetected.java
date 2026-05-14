package com.repocare.backend.hardware.events;

public class LowBatteryDetected extends BaseSensorEvent {
    private final int batteryPercentage;

    public LowBatteryDetected(String deviceId, int batteryPercentage) {
        super(deviceId);
        this.batteryPercentage = batteryPercentage;
    }

    @Override
    public String eventName() {
        return "LowBatteryDetected";
    }

    public int getBatteryPercentage() {
        return batteryPercentage;
    }
}
