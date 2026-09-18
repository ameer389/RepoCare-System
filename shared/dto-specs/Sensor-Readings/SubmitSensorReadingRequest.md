# SubmitSensorReadingRequest DTO

## Purpose

Represents a request from Flutter to submit a sensor reading.

This DTO is used only for supported Flutter BLE flows or approved manual prototype testing.

The primary prototype path is RepoCare Band BLE through Flutter and this authenticated backend contract.

Gateway devices must use the hardware ingestion endpoint instead of this DTO.

---

# Used By

```text
POST /api/v1/sensor-readings
```

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| deviceId | String | Yes | Device identifier linked to the authenticated user. |
| readingType | String | Yes | Type of reading submitted. |
| value | Decimal | Yes | Reading value. |
| unit | String | Yes | Reading unit. |
| recordedAt | Instant | Yes | Timestamp when the reading was recorded by the device. |
| source | String | Yes | Source of the reading. |

---

# Reading Type Values

Possible values:

- heartRate
- spo2
- bodyTemperature
- stressLevel
- glucose

---

# Common Units

| Reading Type | Common Unit |
|-------------|-------------|
| heartRate | bpm |
| spo2 | percent |
| bodyTemperature | celsius |
| stressLevel | score |
| glucose | mg/dL |

---

# Allowed Source Values For This DTO

Flutter may send only:

- FLUTTER_BLE
- MANUAL_TEST

Flutter must not send:

- RASPBERRY_PI_GATEWAY
- EXTERNAL_API
- UNKNOWN

Gateway readings must use:

```text
POST /api/v1/hardware/readings
```

---

# Example - Flutter BLE Heart Rate

```json
{
  "deviceId": "dev_002",
  "readingType": "heartRate",
  "value": 78,
  "unit": "bpm",
  "recordedAt": "2026-07-04T12:00:00Z",
  "source": "FLUTTER_BLE"
}
```

---

# Example - Manual Test Reading

```json
{
  "deviceId": "dev_test_001",
  "readingType": "spo2",
  "value": 97,
  "unit": "percent",
  "recordedAt": "2026-07-04T12:00:00Z",
  "source": "MANUAL_TEST"
}
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Device existence.
- Device ownership.
- Reading type.
- Reading value.
- Unit.
- Recorded timestamp.
- Source.
- Whether Flutter is allowed to submit the reading.
- Whether the reading is duplicated.

---

# Notes

- Flutter must not normalize readings as the source of truth.
- Flutter must not assign reading quality.
- Flutter must not generate alerts.
- Flutter must not calculate health score.
- Flutter must not perform medical interpretation.
- Backend owns validation, normalization, quality evaluation, and storage.
