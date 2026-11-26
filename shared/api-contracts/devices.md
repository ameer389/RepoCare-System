# Devices API Contract

## Implementation status

- Device list/detail `GET` endpoints: `IMPLEMENTED`.
- `POST /api/v1/devices/register`: `IMPLEMENTED` for `FLUTTER_BLE` and `MANUAL_TEST` only. Gateway and external-API registration: `FUTURE` (returns `422` in v1).
- Known limitation (accepted for the prototype): the duplicate check (same `deviceType` + `connectionSource` for the user) is read-then-write, not transactional, so two simultaneous registrations can both succeed.
- `DELETE /api/v1/devices/{deviceId}` (unlink): `CONTRACTED / NOT YET IMPLEMENTED`.

## Overview

The Devices module allows Flutter to display, register, view, and unlink connected health-related devices or data sources.

The primary prototype device is the BLE-connected `REPOCARE_BAND`. Raspberry Pi gateway-connected devices and external API sources remain optional alternatives.

Flutter does not directly write to Firestore.

Flutter communicates with devices only through documented backend APIs.

The backend owns device validation, ownership, registration, status updates, and persistence.

Device data is informational only.

RepoCare does not provide clinical-grade monitoring, emergency detection, diagnosis, treatment, or real-time medical supervision.

---

# Authentication

Every Devices endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access devices linked to their own Firebase UID.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Device Rules

The following rules apply to every Devices endpoint:

- Every device belongs to exactly one authenticated user.
- Users may only access their own devices.
- Device ownership is enforced by the backend.
- Flutter must never read or write Firestore directly.
- Flutter must never be the final source of truth for device ownership.
- Backend validates device registration.
- Backend validates device status and sync information.
- Health Summary reads device data on its next computation (computed on read); device workflows do not call Health Summary.
- Device data is informational and non-clinical.

---

# Device Type Values

Allowed values:

| Device Type | Description |
|------------|-------------|
| REPOCARE_BAND | Current BLE wearable using the XIAO nRF52840 Sense and purchased sensors. |
| HEART_RATE_SENSOR | Device that provides heart rate readings. |
| OXIMETER | Device that provides oxygen saturation readings. |
| GSR_STRESS_SENSOR | Device that provides stress-related GSR readings. |
| GLUCOSE_API_SOURCE | Optional external glucose API source. |
| UNKNOWN_DEVICE | Device type is unknown or not classified yet. |

---

# Connection Source Values

Allowed values:

| Source | Description |
|--------|-------------|
| FLUTTER_BLE | Primary prototype connection through Flutter BLE pairing. |
| RASPBERRY_PI_GATEWAY | Optional/future connection through Raspberry Pi or gateway. |
| EXTERNAL_API | Device data comes from an external API source. |
| MANUAL_TEST | Device is used for prototype or testing purposes. |
| UNKNOWN | Source is unknown or not classified. |

---

# Device Status Values

Allowed values:

| Status | Description |
|--------|-------------|
| CONNECTED | Device is currently connected or available. |
| SYNCED | Device or source has synced recently. |
| DISCONNECTED | Device is not currently connected. |
| LOW_BATTERY | Device reported low battery. |
| UNKNOWN | Device status cannot be determined. |

---

# Endpoints

## GET /api/v1/devices

### Purpose

Returns the authenticated user's connected or registered devices.

This endpoint is used by the Connected Devices screen.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

No query parameters are required in the current prototype.

Devices are returned as a simple list sorted by `updatedAt` descending.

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
  "message": "Devices retrieved successfully.",
  "data": {
    "devices": [
      {
        "deviceId": "dev_001",
        "deviceName": "RepoCare Band",
        "deviceType": "REPOCARE_BAND",
        "connectionSource": "FLUTTER_BLE",
        "gatewayId": null,
        "status": "SYNCED",
        "batteryLevel": 82,
        "lastSyncAt": "2026-07-04T12:00:00Z",
        "createdAt": "2026-07-01T10:00:00Z",
        "updatedAt": "2026-07-04T12:00:00Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Devices/GetDevicesResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 500 | Unexpected server error. |

---

## GET /api/v1/devices/{deviceId}

### Purpose

Returns details for one device owned by the authenticated user.

This endpoint is used when Flutter opens a device details screen.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| deviceId | Yes | Device identifier. |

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
  "message": "Device retrieved successfully.",
  "data": {
    "deviceId": "dev_001",
    "deviceName": "RepoCare Band",
    "deviceType": "REPOCARE_BAND",
    "connectionSource": "FLUTTER_BLE",
    "gatewayId": null,
    "status": "SYNCED",
    "batteryLevel": 82,
    "lastSyncAt": "2026-07-04T12:00:00Z",
    "createdAt": "2026-07-01T10:00:00Z",
    "updatedAt": "2026-07-04T12:00:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Devices/DeviceResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Device not found. |
| 500 | Unexpected server error. |

---

## POST /api/v1/devices/register

### Purpose

Registers or links a device/source to the authenticated user.

This endpoint is used after Flutter BLE pairing, or for a manual test device.

In v1 this endpoint accepts only `connectionSource` `FLUTTER_BLE` and `MANUAL_TEST`, and `gatewayId` must be
`null` (review finding SD-2, 2026-11-26). Any other connection source returns `422` (field `connectionSource`,
"Connection source is not allowed for device registration."), and a non-null `gatewayId` returns `422` (field
`gatewayId`, "Gateway ID must be empty for this connection source."). Gateway (`RASPBERRY_PI_GATEWAY`) and external
API (`EXTERNAL_API`) registration is `FUTURE`; those sources will get their own onboarding path.

For Raspberry Pi or gateway-based integration, the gateway may still use a separate hardware ingestion contract.

This endpoint is mainly for user-facing device registration from Flutter.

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
shared/dto-specs/Devices/RegisterDeviceRequest.md
```

Request Example (Flutter BLE):

```json
{
  "deviceName": "RepoCare Band",
  "deviceType": "REPOCARE_BAND",
  "connectionSource": "FLUTTER_BLE",
  "gatewayId": null
}
```

`FUTURE` (returns `422` in v1), gateway device:

```json
{
  "deviceName": "Oximeter Sensor",
  "deviceType": "OXIMETER",
  "connectionSource": "RASPBERRY_PI_GATEWAY",
  "gatewayId": "gateway_001"
}
```

`FUTURE` (returns `422` in v1), optional glucose API source:

```json
{
  "deviceName": "Glucose Source",
  "deviceType": "GLUCOSE_API_SOURCE",
  "connectionSource": "EXTERNAL_API",
  "gatewayId": null
}
```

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
  "message": "Device registered successfully.",
  "data": {
    "deviceId": "dev_001",
    "deviceName": "RepoCare Band",
    "deviceType": "REPOCARE_BAND",
    "connectionSource": "FLUTTER_BLE",
    "gatewayId": null,
    "status": "CONNECTED",
    "batteryLevel": null,
    "lastSyncAt": null,
    "createdAt": "2026-07-04T12:05:00Z",
    "updatedAt": "2026-07-04T12:05:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:05:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Devices/DeviceResponse.md
```

---

### Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Device name: trimmed, 1–60 characters, no control characters (line breaks, tabs and other ISO control characters
  return `422`, field `deviceName`, "Device name must not contain control characters.").
- Device type.
- Connection source: `FLUTTER_BLE` or `MANUAL_TEST` only in v1 (`422` otherwise).
- Gateway ID: must be `null` in v1 (`422` otherwise).
- Duplicate device registration.
- Whether the device can be linked to the authenticated user.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request. |
| 401 | Authentication required. |
| 409 | Device is already registered or linked. |
| 422 | Validation failed. |
| 500 | Unexpected server error. |

---

## DELETE /api/v1/devices/{deviceId}

### Purpose

Unlinks a device from the authenticated user.

This endpoint is used when the user removes a device from the app.

Unlinking a device does not automatically delete historical sensor readings unless a future requirement explicitly says so.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| deviceId | Yes | Device identifier. |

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
  "message": "Device unlinked successfully.",
  "data": null,
  "errors": null,
  "timestamp": "2026-07-04T12:10:00Z"
}
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Device not found. |
| 500 | Unexpected server error. |

---

# Standard Response Structure

All Devices endpoints follow the standard RepoCare API response format.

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
      "field": "deviceType",
      "message": "Device type is required."
    }
  ],
  "timestamp": "2026-07-04T12:05:00Z"
}
```

---

# Security Rules

The backend enforces the following rules:

- Every request requires a valid Firebase ID Token.
- Users may only access their own devices.
- Device ownership is enforced by the backend.
- Flutter must never access Firestore directly.
- Flutter must never write device records directly to Firestore.
- Gateway ownership must be validated before linking a gateway-connected device.
- Device registration must not expose credentials, device secrets, or gateway tokens.
- Device data is informational and non-clinical.

---

# Update Behavior

After device registration, sync, disconnection, or unlinking, the backend may:

- Update the device status.
- Update `lastSyncAt`.
- Make connected-device data available to Health Summary, which reads it on its next computation.
- After the future Device alert integration is implemented, invoke the catalog-ready `DEVICE_LOW_BATTERY` or `DEVICE_DISCONNECTED` rule from approved lifecycle facts.
- Make device status available for AI RAG context.

---

# Related DTO Specifications

```text
shared/dto-specs/Devices/RegisterDeviceRequest.md
shared/dto-specs/Devices/DeviceResponse.md
shared/dto-specs/Devices/GetDevicesResponse.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/sensor-readings.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/hardware-ingestion.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

```text
PATCH /api/v1/devices/{deviceId}/display-name
GET /api/v1/devices/{deviceId}/sync-status
POST /api/v1/devices/{deviceId}/resync
```

These endpoints are not required in the current prototype.
