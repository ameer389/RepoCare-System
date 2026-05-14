package com.repocare.app.features.hardware.model;

public class SensorReading {
    private String deviceId;
    private String source;
    private String readingType;
    private double value;
    private String unit;
    private double qualityScore;
    private String aggregationLevel;
    private String syncStatus;
    private long capturedAtMillis;
    private long synchronizedAtMillis;

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getReadingType() {
        return readingType;
    }

    public void setReadingType(String readingType) {
        this.readingType = readingType;
    }

    public double getValue() {
        return value;
    }

    public void setValue(double value) {
        this.value = value;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public double getQualityScore() {
        return qualityScore;
    }

    public void setQualityScore(double qualityScore) {
        this.qualityScore = qualityScore;
    }

    public String getAggregationLevel() {
        return aggregationLevel;
    }

    public void setAggregationLevel(String aggregationLevel) {
        this.aggregationLevel = aggregationLevel;
    }

    public String getSyncStatus() {
        return syncStatus;
    }

    public void setSyncStatus(String syncStatus) {
        this.syncStatus = syncStatus;
    }

    public long getCapturedAtMillis() {
        return capturedAtMillis;
    }

    public void setCapturedAtMillis(long capturedAtMillis) {
        this.capturedAtMillis = capturedAtMillis;
    }

    public long getSynchronizedAtMillis() {
        return synchronizedAtMillis;
    }

    public void setSynchronizedAtMillis(long synchronizedAtMillis) {
        this.synchronizedAtMillis = synchronizedAtMillis;
    }
}
