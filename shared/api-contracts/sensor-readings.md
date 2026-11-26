# Sensor Readings API Contract

## Implementation status

- `GET /api/v1/sensor-readings` and `/latest`: `IMPLEMENTED` read endpoints.
- `POST /api/v1/sensor-readings`: `IMPLEMENTED`.
- Processed daily aggregation: `IMPLEMENTED` as an internal, compute-on-read source for Trends (daily mean of `VALID` readings; see `shared/domain/sensor-readings.md`). No new endpoint.

## Overview

The Sensor Readings module allows Flutter to retrieve latest readings and simple reading history for the authenticated user.

Sensor readings primarily come from the RepoCare Band through Flutter BLE. Optional gateway, external API, and manual test sources remain compatible.

The primary prototype path is:

```text
RepoCare Band / sensor
    -> BLE
    -> Flutter
    -> Authenticated Sensor Readings API
    -> Backend Validation And Normalization
    -> Firestore sensorReadings
    -> Flutter Display
```

Flutter may also submit readings from compatible BLE devices through this API when Flutter BLE integration is used.

Flutter must not read Firestore directly.

Flutter must not generate alerts, calculate health score, normalize raw readings as the source of truth, or perform clinical interpretation.

Sensor readings are informational only.

RepoCare does not provide clinical-grade monitoring, emergency detection, diagnosis, treatment, or real-time medical supervision.

---

# Authentication

Every Sensor Readings endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access readings that belong to their own Firebase UID.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Sensor Reading Rules

The following rules apply to every Sensor Readings endpoint:

- Every reading belongs to exactly one authenticated user.
- Users may only access their own readings.
- Reading ownership is enforced by the backend.
- Flutter must never read Firestore directly.
- Flutter must never calculate health score.
- Flutter must never generate health alerts.
- Flutter must never perform medical interpretation.
- Backend validates reading type, value, unit, timestamp, device ownership, and source.
- Backend normalizes readings where needed.
- Stored readings are picked up by Health Summary on its next computation (computed on read); Sensor Readings does not call Health Summary.
- A future Sensor integration may invoke the catalog-ready `SENSOR_SYNC_STALE` rule after its stale duration/trigger is approved. `INVALID` readings must never be valid alert evidence.
- Readings are informational and non-clinical.

---

# Reading Type Values

Allowed values:

| Reading Type | Description |
|-------------|-------------|
| heartRate | Heart rate reading. |
| spo2 | Oxygen saturation reading. |
| bodyTemperature | Wrist body/skin temperature reading. |
| stressLevel | Optional/future stress-related reading when suitable hardware exists. |
| glucose | Glucose reading from optional external API source. |

---

# Common Units

Expected units:

| Reading Type | Common Unit |
|-------------|-------------|
| heartRate | bpm |
| spo2 | percent |
| bodyTemperature | celsius |
| stressLevel | score |
| glucose | mg/dL |

The backend validates and normalizes units where supported.

---

# Reading Quality Values

Allowed values:

| Quality | Description |
|---------|-------------|
| VALID | Reading passed backend validation. |
| SUSPECT | Reading may be unusual or low confidence but is still stored. |
| INVALID | Reading failed validation and should not be used in summaries. |
| UNKNOWN | Reading quality could not be determined. |

Flutter must not assign reading quality.

The backend owns quality evaluation.

`INVALID` readings must not be used as valid evidence by Health Summary, Trends, Health Alerts, or AI context.

---

# Source Values

Allowed values:

| Source | Description |
|--------|-------------|
| RASPBERRY_PI_GATEWAY | Reading came from Raspberry Pi or gateway ingestion. |
| FLUTTER_BLE | Reading came from Flutter BLE communication. |
| EXTERNAL_API | Reading came from an external provider API. |
| MANUAL_TEST | Reading was created for prototype or testing purposes. |
| UNKNOWN | Source is unknown or not classified. |

---

# Endpoints

## GET /api/v1/sensor-readings/latest

### Purpose

Returns the latest available readings for the authenticated user.

This endpoint is used by the dashboard, connected device details, and health summary screens.

The response may contain the latest reading for each reading type or each device.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| deviceId | No | Filter latest readings for one device. |
| readingType | No | Filter latest readings by reading type. |

If no query parameters are provided, the backend returns the latest available readings for the user.

---

### Success Response

Status Code:

```text
200 OK
```

Response:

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
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Sensor-Readings/GetLatestSensorReadingsResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 422 | Invalid filter value. |
| 500 | Unexpected server error. |

---

## GET /api/v1/sensor-readings

### Purpose

Returns simple reading history for the authenticated user.

This endpoint is used by reading history screens, device details, and simple trend views.

The current prototype returns a limited simple list, not heavy analytics.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| deviceId | No | Filter readings by device. |
| readingType | No | Filter readings by type. |
| from | No | Start timestamp filter. |
| to | No | End timestamp filter. |
| limit | No | Maximum number of readings to return. |

`from` and `to` are ISO-8601 date-times (for example `2026-07-04T12:00:00Z`) and are inclusive. `from` later than `to`
returns `422` with `errors[0].field = "from"`. A `from`, `to` or `limit` that cannot be read returns `422` with that
parameter as `errors[0].field` (the same rule Trends uses for its own query parameters).

Default sorting:

```text
recordedAt descending
```

Default limit:

```text
50
```

---

### Success Response

Status Code:

```text
200 OK
```

Response:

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

DTO Reference:

```text
shared/dto-specs/Sensor-Readings/GetSensorReadingsResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 422 | Invalid filter value: unsupported `readingType`, `limit` outside 1–200, `from` later than `to`, or a `from`, `to` or `limit` that cannot be read. `errors[0].field` names the parameter. |
| 500 | Unexpected server error. |

---

## POST /api/v1/sensor-readings

### Purpose

Submits a reading from Flutter BLE or manual prototype testing.

This endpoint is the contracted primary submission boundary for the RepoCare Band BLE flow.

Flutter should use this endpoint only when the reading comes from a supported Flutter BLE flow or approved manual test flow.

Optional gateway devices use:

```text
POST /api/v1/hardware/readings
```

defined in:

```text
shared/api-contracts/hardware-ingestion.md
```

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Request

DTO Reference:

```text
shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md
```

Request Example:

```json
{
  "deviceId": "dev_002",
  "readingType": "heartRate",
  "value": 78,
  "unit": "bpm",
  "recordedAt": "2026-07-04T12:00:00Z",
  "source": "FLUTTER_BLE",
  "clientReadingId": "A1B2C3D4E5F60718-1A2B3C4D-5"
}
```

`clientReadingId` is optional. See Duplicate submissions below.

---

### Success Response

Status Code:

```text
201 Created
```

Response:

```json
{
  "success": true,
  "message": "Sensor reading submitted successfully.",
  "data": {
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
  },
  "errors": null,
  "timestamp": "2026-07-04T12:00:05Z"
}
```

DTO Reference:

```text
shared/dto-specs/Sensor-Readings/SensorReadingResponse.md
```

---

### Duplicate submissions (`clientReadingId`)

The Band resends a buffered result until the phone confirms the backend saved it, so the same measurement can be
submitted twice after a lost response. `clientReadingId` makes a resend safe:

- Without `clientReadingId`, behaviour is unchanged: every valid submission stores a new reading and returns `201`.
- With `clientReadingId`, the backend derives the reading's id from the authenticated `uid`, `readingType` and
  `clientReadingId`. The first submission stores the reading and returns `201 Created`. A later submission with the
  same three values stores nothing, does not change the device's sync state, and returns `200 OK` with the message
  `Sensor reading already submitted.` and the stored reading, unchanged (even if other fields of the resent body
  differ).
- The same `clientReadingId` from another user, or for another `readingType`, is a different reading.
- Format and the Band key are defined in `shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md`. A value
  that does not match returns `422` with `errors[0].field = "clientReadingId"`.

Repeat response:

```text
200 OK
```

```json
{
  "success": true,
  "message": "Sensor reading already submitted.",
  "data": {
    "readingId": "reading_6f1c0e2b9d4a7c3e5b8a1f0d2c4e6a8b9d1f3e5a7c9b0d2e4f6a8c0e2b4d6f8a",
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
  },
  "errors": null,
  "timestamp": "2026-07-04T12:00:09Z"
}
```

---

### Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Device ownership.
- Reading type.
- Reading value.
- Unit.
- Recorded timestamp.
- Source.
- Whether the reading can be accepted from Flutter.
- `recordedAt` window: at most 5 minutes after the server time (`422`, field `recordedAt`, "Recorded timestamp must
  not be more than 5 minutes in the future.") and at most 7 days before it (`422`, field `recordedAt`, "Recorded
  timestamp must be within the last 7 days.").
- `clientReadingId`, when present (see Duplicate submissions).

Allowed source values for this endpoint:

```text
FLUTTER_BLE
MANUAL_TEST
```

Gateway readings must not use this endpoint.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Device not found. |
| 422 | Validation failed. |
| 500 | Unexpected server error. |

---

# Standard Response Structure

All Sensor Readings endpoints follow the standard RepoCare API response format.

Successful Response:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

Validation Error:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "readingType",
      "message": "Reading type is not supported."
    }
  ],
  "timestamp": "2026-07-04T12:05:00Z"
}
```

---

# Security Rules

The backend enforces the following rules:

- Every request requires a valid Firebase ID Token.
- Users may only access their own readings.
- Reading ownership is enforced by the backend.
- Device ownership is enforced by the backend.
- Flutter must never access Firestore directly.
- Flutter must never generate health alerts.
- Flutter must never calculate health scores.
- Flutter must never perform clinical interpretation.
- Hardware gateway ingestion must use the hardware ingestion contract, not the Flutter reading submission endpoint.

---

# Update Behavior

After a valid reading is stored, the backend may:

- Update the related device `lastSyncAt`.
- Update the related device status.
- Make sync time and device data available to Health Summary, which derives `lastSensorSync` and `connectedDevices` on its next computation.
- A future Sensor integration may evaluate the catalog-ready `SENSOR_SYNC_STALE` rule using an approved stale duration; this trigger is not implemented or defined by the current read workflow.
- Make normalized reading summaries available for AI RAG context.

---

# Related DTO Specifications

```text
shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md
shared/dto-specs/Sensor-Readings/SensorReadingResponse.md
shared/dto-specs/Sensor-Readings/GetSensorReadingsResponse.md
shared/dto-specs/Sensor-Readings/GetLatestSensorReadingsResponse.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/sensor-readings.md
shared/api-contracts/devices.md
shared/api-contracts/hardware-ingestion.md
shared/domain/health-summary.md
shared/api-contracts/alerts.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

```text
GET /api/v1/sensor-readings/trends
GET /api/v1/sensor-readings/summary
DELETE /api/v1/sensor-readings/{readingId}
```

These endpoints are not required in the current prototype.
