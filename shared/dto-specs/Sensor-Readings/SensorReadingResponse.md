# SensorReadingResponse DTO

## Purpose

Represents one normalized sensor reading returned to Flutter.

This DTO is used to display latest readings, reading history, and accepted submitted readings.

Sensor readings are informational only and must not be treated as clinical monitoring.

---

# Returned By

```text
GET /api/v1/sensor-readings/latest
GET /api/v1/sensor-readings
POST /api/v1/sensor-readings
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| readingId | String | No | Unique sensor reading identifier. |
| deviceId | String | No | Device that produced the reading. |
| deviceName | String | Yes | User-facing device name. |
| readingType | String | No | Type of reading. |
| value | Decimal | No | Normalized reading value. |
| unit | String | No | Normalized reading unit. |
| quality | String | No | Backend-evaluated reading quality. |
| source | String | No | Source of the reading. |
| recordedAt | Instant | No | Timestamp when the reading was recorded. |
| receivedAt | Instant | No | Timestamp when backend received the reading. |
| syncBatchId | String | Yes | Batch identifier when reading came from gateway sync. |

---

# Reading Type Values

Possible values:

- heartRate
- spo2
- bodyTemperature
- stressLevel
- glucose

---

# Quality Values

Possible values:

- VALID
- SUSPECT
- INVALID
- UNKNOWN

Backend owns quality evaluation.

Flutter must not assign or override reading quality.

---

# Source Values

Possible values:

- RASPBERRY_PI_GATEWAY
- FLUTTER_BLE
- EXTERNAL_API
- MANUAL_TEST
- UNKNOWN

---

# Example - Oximeter Reading

```json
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
```

---

# Example - Heart Rate Reading

```json
{
  "readingId": "reading_002",
  "deviceId": "dev_002",
  "deviceName": "Heart Rate Sensor",
  "readingType": "heartRate",
  "value": 78,
  "unit": "bpm",
  "quality": "VALID",
  "source": "FLUTTER_BLE",
  "recordedAt": "2026-07-04T12:00:00Z",
  "receivedAt": "2026-07-04T12:00:05Z",
  "syncBatchId": null
}
```

---

# Example - Glucose Reading

```json
{
  "readingId": "reading_003",
  "deviceId": "glucose_api_001",
  "deviceName": "Glucose Source",
  "readingType": "glucose",
  "value": 112,
  "unit": "mg/dL",
  "quality": "VALID",
  "source": "EXTERNAL_API",
  "recordedAt": "2026-07-04T08:30:00Z",
  "receivedAt": "2026-07-04T08:31:00Z",
  "syncBatchId": null
}
```

---

# Notes

- Flutter displays this DTO only.
- Flutter must not calculate health score from this DTO.
- Flutter must not generate alerts from this DTO.
- Flutter must not perform clinical interpretation.
- Backend owns reading validation, normalization, quality evaluation, and ownership checks.
- `INVALID` readings must not be used as valid Health Summary, Trends, Health Alert, or AI evidence.
- Reading values are informational and non-clinical.
- Glucose readings must not be used for insulin decisions inside RepoCare.
