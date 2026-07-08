# GetSensorReadingsResponse DTO

## Purpose

Represents a simple list of sensor readings returned for the authenticated user.

This DTO is used for reading history, device details, and simple trend screens.

The current prototype returns a limited list, not heavy analytics.

---

# Returned By

```text
GET /api/v1/sensor-readings
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| readings | List<SensorReadingResponse> | No | List of sensor readings owned by the authenticated user. |

---

# Sorting

Default sorting:

```text
recordedAt descending
```

This means newest readings appear first.

---

# Default Limit

Default limit:

```text
50
```

The backend may enforce a maximum limit to avoid heavy responses.

---

# Example

```json
{
  "readings": [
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
      "recordedAt": "2026-07-04T11:59:00Z",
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
  "readings": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Sensor readings retrieved successfully.",
  "data": {
    "readings": [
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

- This DTO returns readings that belong to the authenticated user only.
- Flutter must not read `sensorReadings` directly from Firestore.
- Flutter must not normalize or reinterpret readings.
- Backend owns filtering, validation, and ownership enforcement.
- This DTO is for simple history, not heavy analytics.