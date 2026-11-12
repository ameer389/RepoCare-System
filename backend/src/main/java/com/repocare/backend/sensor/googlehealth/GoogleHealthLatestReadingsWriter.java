package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.SensorReadingWriteRepository;
import com.repocare.backend.sensor.googlehealth.GoogleHealthDataPointMapper.SamplePoint;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes at most one "latest" Google Health document per reading type per user into {@code sensorReadings}
 * (design G9), overwritten on every sync so the collection never accumulates snapshots.
 *
 * <p>Only called when {@code REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED=true}. It is off by default (G16) because
 * {@code sensorReadings} feeds the Dashboard and AI context.
 */
public class GoogleHealthLatestReadingsWriter {

    static final String DEVICE_ID = "google-health";
    static final String DEVICE_NAME = "Google Health";

    private final SensorReadingWriteRepository repository;

    public GoogleHealthLatestReadingsWriter(SensorReadingWriteRepository repository) {
        this.repository = repository;
    }

    static String documentId(String uid, String readingType) {
        return "gh_" + uid + "_" + readingType;
    }

    public void write(String uid, SamplePoint latestHeartRate, DailyMetricDocument latestSpo2, Instant now) {
        if (latestHeartRate != null) {
            double bpm = latestHeartRate.value();
            repository.upsert(reading(uid, "heartRate", bpm, "bpm", bpm >= 25 && bpm <= 250,
                    latestHeartRate.time(), now), metadata("LATEST_SAMPLE"));
        }
        if (latestSpo2 != null && latestSpo2.value() != null) {
            double percent = latestSpo2.value();
            Instant recordedAt = latestSpo2.date().atTime(LocalTime.NOON).toInstant(ZoneOffset.UTC);
            repository.upsert(reading(uid, "spo2", percent, "percent", percent >= 70 && percent <= 100, recordedAt,
                    now), metadata("DAILY_AVERAGE"));
        }
    }

    public void delete(String uid) {
        repository.deleteByIds(uid, List.of(documentId(uid, "heartRate"), documentId(uid, "spo2")));
    }

    private static SensorReadingDocument reading(String uid, String readingType, double value, String unit,
            boolean plausible, Instant recordedAt, Instant now) {
        String documentId = documentId(uid, readingType);
        return new SensorReadingDocument(documentId, uid, documentId, DEVICE_ID, DEVICE_NAME, readingType, value, unit,
                plausible ? "VALID" : "SUSPECT", "EXTERNAL_API", recordedAt, now, null);
    }

    private static Map<String, Object> metadata(String aggregation) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("provider", GoogleHealthScopes.PROVIDER);
        metadata.put("origin", GoogleHealthJson.ORIGIN_WEARABLE);
        metadata.put("aggregation", aggregation);
        return metadata;
    }
}
