package com.repocare.backend.hardware.events;

public class SyncCompleted extends BaseSensorEvent {
    private final String syncBatchId;

    public SyncCompleted(String deviceId, String syncBatchId) {
        super(deviceId);
        this.syncBatchId = syncBatchId;
    }

    @Override
    public String eventName() {
        return "SyncCompleted";
    }

    public String getSyncBatchId() {
        return syncBatchId;
    }
}
