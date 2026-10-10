# Hardware Ingestion API Contract

## Status

`FUTURE / OPTIONAL ALTERNATIVE` — retained for compatibility and possible gateway prototypes. It is not the primary RepoCare Band path and is not currently implemented.

## Overview

The Hardware Ingestion module defines how Raspberry Pi, gateway devices, or trusted hardware bridges send sensor readings to the RepoCare backend.

This contract is mainly used by the Hardware Team and Backend Team.

The optional gateway path is:

```text
Sensor / Device Source
    -> Raspberry Pi / Gateway
    -> Backend Hardware Ingestion API
    -> Backend Validation And Normalization
    -> Firestore sensorReadings
    -> Health Summary / Health Alerts / AI Context
    -> Flutter Display
```

Flutter should not use this contract.

Flutter uses regular user APIs such as:

```text
GET /api/v1/devices
GET /api/v1/sensor-readings
GET /api/v1/sensor-readings/latest
```

Hardware ingestion is informational only.

RepoCare does not provide clinical-grade monitoring, emergency detection, diagnosis, treatment, or real-time medical supervision.

---

# Authentication

Hardware ingestion does not use Firebase user authentication.

A Raspberry Pi or gateway is not a normal Flutter user.

Instead, hardware ingestion must use a backend-controlled gateway authentication mechanism.

Recommended header:

```text
X-Gateway-Token: <Gateway Token>
```

The backend validates the gateway token before accepting readings.

The gateway token must be issued and managed by the backend.

Gateway tokens must never be stored in Flutter.

Gateway tokens must never be committed to GitHub.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Hardware Ingestion Rules

The following rules apply to hardware ingestion:

- Only trusted gateways may send readings.
- Every gateway must be registered or recognized by the backend.
- Gateway authentication is required.
- Hardware must never write directly to Firestore.
- Hardware must never access Firebase Storage.
- Hardware must never receive Firebase service account credentials.
- Hardware must not send user passwords.
- Backend maps gateway and device identifiers to the correct user.
- Backend validates every reading before storage.
- Backend normalizes readings where needed.
- Backend may reject invalid readings.
- Backend may mark suspicious readings as `SUSPECT`.
- Accepted readings are picked up by Health Summary on its next computation (computed on read); ingestion does not call Health Summary.
- Future Device/Sensor integrations may invoke only approved Health Alert rules from processed facts; this optional gateway contract does not define alert triggers.
- Sensor readings are informational and non-clinical.

---

# Supported Reading Types

Allowed reading types:

| Reading Type | Description |
|-------------|-------------|
| heartRate | Heart rate reading. |
| spo2 | Oxygen saturation reading. |
| bodyTemperature | Wrist body/skin temperature reading. |
| stressLevel | Optional/future stress-related reading when suitable hardware exists. |
| glucose | Glucose reading from optional external source if backend allows it. |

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

# Source Values

For this contract, the expected source is usually:

```text
RASPBERRY_PI_GATEWAY
```

Other source values may be rejected unless explicitly approved by backend rules.

---

# Endpoint

## POST /api/v1/hardware/readings

### Purpose

Accepts a batch of sensor readings from a Raspberry Pi, gateway, or trusted hardware bridge.

This endpoint is an optional alternative ingestion path. The primary current prototype uses RepoCare Band BLE through Flutter and the authenticated Sensor Readings API.

---

### Authentication

Required.

Gateway Header:

```text
X-Gateway-Token: <Gateway Token>
```

---

### Request

DTO Reference:

```text
shared/dto-specs/Hardware-Ingestion/HardwareReadingsIngestionRequest.md
```

Request Example:

```json
{
  "gatewayId": "gateway_001",
  "syncBatchId": "batch_001",
  "source": "RASPBERRY_PI_GATEWAY",
  "sentAt": "2026-07-04T12:00:05Z",
  "readings": [
    {
      "deviceId": "dev_001",
      "readingType": "spo2",
      "value": 97,
      "unit": "percent",
      "recordedAt": "2026-07-04T12:00:00Z",
      "metadata": {
        "signalStrength": "good"
      }
    },
    {
      "deviceId": "dev_002",
      "readingType": "heartRate",
      "value": 78,
      "unit": "bpm",
      "recordedAt": "2026-07-04T12:00:00Z",
      "metadata": {
        "signalStrength": "good"
      }
    }
  ]
}
```

---

### Request Fields

| Field | Required | Description |
|-------|----------|-------------|
| gatewayId | Yes | Gateway identifier registered or recognized by the backend. |
| syncBatchId | Yes | Unique batch identifier for duplicate detection. |
| source | Yes | Source of readings. Usually `RASPBERRY_PI_GATEWAY`. |
| sentAt | Yes | Timestamp when the gateway sent the batch. |
| readings | Yes | List of readings included in this batch. |

---

### Reading Item Fields

| Field | Required | Description |
|-------|----------|-------------|
| deviceId | Yes | Device identifier that produced the reading. |
| readingType | Yes | Type of reading. |
| value | Yes | Reading value. |
| unit | Yes | Reading unit. |
| recordedAt | Yes | Timestamp when the reading was recorded. |
| metadata | No | Optional hardware metadata. |

---

### Success Response

Status Code:

```text
202 Accepted
```

Response:

```json
{
  "success": true,
  "message": "Hardware readings accepted.",
  "data": {
    "gatewayId": "gateway_001",
    "syncBatchId": "batch_001",
    "acceptedCount": 2,
    "rejectedCount": 0,
    "duplicateCount": 0,
    "results": [
      {
        "deviceId": "dev_001",
        "readingType": "spo2",
        "status": "ACCEPTED",
        "readingId": "reading_001",
        "message": "Reading accepted."
      },
      {
        "deviceId": "dev_002",
        "readingType": "heartRate",
        "status": "ACCEPTED",
        "readingId": "reading_002",
        "message": "Reading accepted."
      }
    ],
    "receivedAt": "2026-07-04T12:00:06Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:00:06Z"
}
```

DTO Reference:

```text
shared/dto-specs/Hardware-Ingestion/HardwareReadingsIngestionResponse.md
```

---

### Partial Acceptance Response

If some readings are accepted and others are rejected, the backend may still return:

```text
202 Accepted
```

Response Example:

```json
{
  "success": true,
  "message": "Hardware readings partially accepted.",
  "data": {
    "gatewayId": "gateway_001",
    "syncBatchId": "batch_002",
    "acceptedCount": 1,
    "rejectedCount": 1,
    "duplicateCount": 0,
    "results": [
      {
        "deviceId": "dev_001",
        "readingType": "spo2",
        "status": "ACCEPTED",
        "readingId": "reading_010",
        "message": "Reading accepted."
      },
      {
        "deviceId": "dev_002",
        "readingType": "heartRate",
        "status": "REJECTED",
        "readingId": null,
        "message": "Invalid heart rate value."
      }
    ],
    "receivedAt": "2026-07-04T12:05:06Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:06Z"
}
```

---

### Ingestion Result Status Values

Allowed values:

| Status | Description |
|--------|-------------|
| ACCEPTED | Reading passed validation and was accepted. |
| REJECTED | Reading failed validation and was not accepted. |
| DUPLICATE | Reading or batch was already received. |

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request format. |
| 401 | Missing or invalid gateway token. |
| 403 | Gateway is not authorized. |
| 404 | Gateway or device was not found. |
| 409 | Entire sync batch was already received. |
| 413 | Payload is too large. |
| 422 | Validation failed. |
| 500 | Unexpected server error. |

---

# Validation Rules

The backend validates:

- Gateway token.
- Gateway identity.
- Gateway authorization.
- Gateway-to-user mapping.
- Device existence.
- Device ownership or gateway linkage.
- Sync batch ID.
- Duplicate readings.
- Reading type.
- Reading value.
- Unit.
- Recorded timestamp.
- Source.
- Payload size.
- Optional metadata format.

---

# Duplicate Handling

The `syncBatchId` is used to prevent duplicate ingestion.

Rules:

- A gateway should generate a unique `syncBatchId` for each batch.
- The backend should detect duplicate batches.
- Duplicate readings should not create duplicate Firestore records.
- Duplicate items may be reported as `DUPLICATE`.

---

# Gateway Mapping Rules

The backend maps readings to users using gateway and device relationships.

Accepted mapping examples:

```text
gatewayId -> userId
gatewayId + deviceId -> userId
deviceId -> userId
```

The backend decides the final mapping.

Hardware payloads must not be trusted as the final ownership source.

The backend must reject readings from unknown or unauthorized gateways.

---

# Security Rules

- Gateway tokens must be stored securely on the gateway.
- Gateway tokens must not be stored in Flutter.
- Gateway tokens must not be sent to AI modules.
- Gateway tokens must not be committed to GitHub.
- Firebase service account credentials must never be placed on hardware devices.
- Hardware must not write directly to Firestore.
- Hardware must communicate only through backend ingestion APIs.
- Backend must validate every gateway request.
- Backend must validate every reading.

---

# Backend Processing Behavior

After accepting readings, the backend may:

- Store readings in `sensorReadings`.
- Update related device `lastSyncAt`.
- Update related device status.
- Make sync time and device data available to Health Summary, which derives `lastSensorSync` and `connectedDevices` on its next computation.
- Make approved processed facts available to future Device/Sensor alert integrations without generating unapproved rules here.
- Make normalized sensor summaries available for AI RAG context.

---

# Health Summary Integration

Accepted readings may affect:

- Latest sensor readings.
- Last sensor sync timestamp.
- Connected device summary.
- Overall health summary.
- AI context availability.

Health Summary must store lightweight dashboard-ready data.

It must not store every raw reading.

---

# Health Alerts Integration

This optional/future transport does not define Health Alert triggers. Later source-owner integrations may use the catalog-ready `DEVICE_LOW_BATTERY`, `DEVICE_DISCONNECTED`, or `SENSOR_SYNC_STALE` rules after their lifecycle/stale criteria are approved.

`INVALID` readings and rejected gateway payloads must never act as valid alert evidence. Alerts remain informational, and severity is application-level priority rather than clinical emergency severity.

---

# AI Integration

AI modules may use processed summaries generated from sensor readings.

AI modules must not receive:

- Raw hardware packets.
- Gateway tokens.
- Device secrets.
- Firebase credentials.
- Unvalidated readings.
- Full Firestore documents.

AI responses must remain non-diagnostic.

---

# Related DTO Specifications

```text
shared/dto-specs/Hardware-Ingestion/HardwareReadingsIngestionRequest.md
shared/dto-specs/Hardware-Ingestion/HardwareReadingItem.md
shared/dto-specs/Hardware-Ingestion/HardwareReadingsIngestionResponse.md
shared/dto-specs/Hardware-Ingestion/HardwareReadingIngestionResult.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/sensor-readings.md
shared/api-contracts/devices.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/alerts.md
shared/domain/health-summary.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

```text
POST /api/v1/hardware/gateways/register
PATCH /api/v1/hardware/gateways/{gatewayId}/status
GET /api/v1/hardware/gateways/{gatewayId}/health
```

These endpoints are not required in the current prototype.
