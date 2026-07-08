# GetLatestSensorReadingsResponse DTO

## Purpose

Represents the latest available sensor readings for the authenticated user.

This DTO is used by the dashboard, connected device details, and health summary-related screens.

The response may include the latest reading for each reading type or each device.

---

# Returned By

```text
GET /api/v1/sensor-readings/latest
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| latestReadings | List<SensorReadingResponse> | No | Latest available readings for the authenticated user. |

---

# Example

```json
{
  "latestReadings": [
    {
      "readingId": "reading_001",
      "deviceId": "dev_001",
      "deviceName": "Oximeter Sensor",
      "readingType": "spo2",
      "value": 97,
      "unit": "percent",
      "quality": "VALID",
      "source": "RASPBERRY_PI_GATEWAY",
      "recordedAt": "2026-07-04T12:00:00Z",
      "receivedAt": "2026-07-04T12:00:05Z",
      "syncBatchId": "batch_001"
    },
    {
      "readingId": "reading_002",
      "deviceId": "dev_002",
      "deviceName": "Heart Rate Sensor",
      "readingType": "heartRate",
      "value": 78,
      "unit": "bpm",
      "quality": "VALID",
      "source": "RASPBERRY_PI_GATEWAY",
      "recordedAt": "2026-07-04T12:00:00Z",
      "receivedAt": "2026-07-04T12:00:05Z",
      "syncBatchId": "batch_001"
    }
  ]
}
```

---

# Empty Example

```json
{
  "latestReadings": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Latest sensor readings retrieved successfully.",
  "data": {
    "latestReadings": [
      {
        "readingId": "reading_001",
        "deviceId": "dev_001",
        "deviceName": "Oximeter Sensor",
        "readingType": "spo2",
        "value": 97,
        "unit": "percent",
        "quality": "VALID",
        "source": "RASPBERRY_PI_GATEWAY",
        "recordedAt": "2026-07-04T12:00:00Z",
        "receivedAt": "2026-07-04T12:00:05Z",
        "syncBatchId": "batch_001"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

---

# Notes

- Flutter uses this DTO for lightweight latest-reading display.
- Flutter must not scan all reading history to calculate latest readings.
- Backend returns prepared latest readings.
- Backend owns filtering, ownership validation, and reading selection.
- Latest readings are informational and non-clinical.