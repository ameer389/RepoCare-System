# HardwareReadingItem DTO

## Purpose

Represents one reading item inside a hardware ingestion batch.

This DTO is nested inside `HardwareReadingsIngestionRequest`.

Each item represents one sensor reading collected by a Raspberry Pi, gateway, or trusted hardware bridge.

---

# Used By

```text
HardwareReadingsIngestionRequest
```

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| deviceId | String | Yes | Device identifier that produced the reading. |
| readingType | String | Yes | Type of reading. |
| value | Decimal | Yes | Reading value. |
| unit | String | Yes | Reading unit. |
| recordedAt | Instant | Yes | Timestamp when the reading was recorded by the device. |
| metadata | Object | No | Optional hardware metadata. |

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

# Metadata Examples

Metadata is optional.

It may include hardware-specific information such as:

```json
{
  "signalStrength": "good",
  "batteryLevel": 82,
  "firmwareVersion": "1.0.0"
}
```

Metadata must not include:

- User passwords
- Firebase credentials
- Gateway tokens
- Device secrets
- API keys

---

# Example - SpO2

```json
{
  "deviceId": "dev_001",
  "readingType": "spo2",
  "value": 97,
  "unit": "percent",
  "recordedAt": "2026-07-04T12:00:00Z",
  "metadata": {
    "signalStrength": "good"
  }
}
```

---

# Example - Heart Rate

```json
{
  "deviceId": "dev_002",
  "readingType": "heartRate",
  "value": 78,
  "unit": "bpm",
  "recordedAt": "2026-07-04T12:00:00Z",
  "metadata": {
    "signalStrength": "good",
    "batteryLevel": 82
  }
}
```

---

# Example - GSR Stress

```json
{
  "deviceId": "dev_003",
  "readingType": "stressLevel",
  "value": 41,
  "unit": "score",
  "recordedAt": "2026-07-04T12:00:00Z",
  "metadata": {
    "rawGsrValue": 526
  }
}
```

---

# Validation Rules

The backend validates:

- Device existence.
- Device-to-gateway relationship.
- Device-to-user mapping.
- Reading type.
- Reading value.
- Unit.
- Recorded timestamp.
- Metadata format.
- Duplicate reading possibility.

---

# Notes

- Backend may normalize the value before storage.
- Backend may mark the reading as `VALID`, `SUSPECT`, or `INVALID`.
- Hardware should send clean structured values when possible.
- Raw hardware-specific values should stay in metadata when needed.
- Flutter never receives raw hardware packets directly.
