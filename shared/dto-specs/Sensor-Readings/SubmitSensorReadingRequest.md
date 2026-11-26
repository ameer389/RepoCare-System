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
| recordedAt | Instant | Yes | Timestamp when the reading was recorded by the device. At most 5 minutes in the future and at most 7 days old (server time). |
| source | String | Yes | Source of the reading. |
| clientReadingId | String | No | Client key that makes a resend of the same reading safe. 1–64 characters: letters, digits, `.`, `_`, `:` or `-`, starting with a letter or digit. See Duplicate Detection. |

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

# Example - Flutter BLE Reading With clientReadingId

One Band result (serial `A1B2C3D4E5F60718`, bootId `0x1A2B3C4D`, sequence 5) produces one submission per reading type,
all with the same `clientReadingId`:

```json
{
  "deviceId": "dev_002",
  "readingType": "spo2",
  "value": 97,
  "unit": "percent",
  "recordedAt": "2026-07-04T12:00:00Z",
  "source": "FLUTTER_BLE",
  "clientReadingId": "A1B2C3D4E5F60718-1A2B3C4D-5"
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
- Whether the reading is duplicated, when `clientReadingId` is sent (see Duplicate Detection).

Validation errors return `422 Validation failed.` with the field name:

| Field | Message |
|-------|---------|
| recordedAt | Recorded timestamp must not be more than 5 minutes in the future. |
| recordedAt | Recorded timestamp must be within the last 7 days. |
| clientReadingId | Client reading ID must be 1 to 64 letters, digits, '.', '_', ':' or '-', starting with a letter or digit. |

---

# Duplicate Detection

`clientReadingId` is optional. Without it, every valid submission stores a new reading (`201`).

With it, the stored reading's id is derived from the authenticated `uid`, the `readingType` and the `clientReadingId`
(a SHA-256 hash, so the id reveals none of them). The first submission returns `201 Created`. A repeat with the same
three values returns `200 OK`, message `Sensor reading already submitted.`, with the stored reading unchanged; nothing
is written and the device's sync state is not changed. The same `clientReadingId` from another user, or for another
reading type, is a separate reading.

RepoCare Band format (from `hardware/protocols/REPOCARE_BAND_BLE_PROTOCOL.md`, sections 4, 6 and 8–9):

```text
{serial}-{bootId}-{sequence}
```

| Part | Format | Source |
|------|--------|--------|
| serial | 16 uppercase hex characters | Device Information Service, Serial Number String (`0x2A25`) |
| bootId | 8 uppercase hex characters, zero-padded (`uint32`) | Measurement packet `bootId` |
| sequence | decimal, no padding (`uint16`, 0–65535) | Measurement packet `sequence` |

Example: `A1B2C3D4E5F60718-1A2B3C4D-5`. One Band result carries several reading types (heart rate, SpO2, skin
temperature); Flutter sends the same `clientReadingId` with each of them, and the backend keeps them apart by
`readingType`. Flutter sends the BLE `ACK` for a result only after every reading from it got `201` or `200`.

Other clients (for example `MANUAL_TEST`) may send any value that matches the character rule, or leave the field out.

---

# Notes

- Flutter must not normalize readings as the source of truth.
- Flutter must not assign reading quality.
- Flutter must not generate alerts.
- Flutter must not calculate health score.
- Flutter must not perform medical interpretation.
- Backend owns validation, normalization, quality evaluation, and storage.
