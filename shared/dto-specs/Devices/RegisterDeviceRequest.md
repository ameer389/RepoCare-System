# RegisterDeviceRequest DTO

## Purpose

Represents a request from Flutter to register or link a device or external data source to the authenticated user.

This DTO is used for Flutter BLE devices and manual test devices.

In v1 this endpoint accepts only `connectionSource` `FLUTTER_BLE` and `MANUAL_TEST`, and `gatewayId` must be
`null` (review finding SD-2, 2026-11-26). Any other connection source returns `422` (field `connectionSource`,
"Connection source is not allowed for device registration."), and a non-null `gatewayId` returns `422` (field
`gatewayId`, "Gateway ID must be empty for this connection source."). Gateway (`RASPBERRY_PI_GATEWAY`) and external
API (`EXTERNAL_API`) registration is `FUTURE`; those sources will get their own onboarding path.

Flutter sends this request to the backend only.

The backend validates ownership, device type, connection source, gateway relationship, and duplicate registration.

---

# Used By

```text
POST /api/v1/devices/register
```

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| deviceName | String | Yes | User-facing device name. Trimmed; 1–60 characters; no control characters. |
| deviceType | String | Yes | Type of device or data source. |
| connectionSource | String | Yes | How the device/source connects to RepoCare. v1 accepts `FLUTTER_BLE` and `MANUAL_TEST` only. |
| gatewayId | String | No | Must be `null` in v1. Raspberry Pi or gateway identifier for future gateway registration. |

---

# Device Type Values

Possible values:

- REPOCARE_BAND
- HEART_RATE_SENSOR
- OXIMETER
- GSR_STRESS_SENSOR
- GLUCOSE_API_SOURCE
- UNKNOWN_DEVICE

---

# Connection Source Values

Accepted by registration in v1:

- FLUTTER_BLE
- MANUAL_TEST

Defined but rejected with `422` by registration in v1 (`FUTURE`):

- RASPBERRY_PI_GATEWAY
- EXTERNAL_API
- UNKNOWN

---

# Example - Gateway Device (`FUTURE`, returns `422` in v1)

```json
{
  "deviceName": "Oximeter Sensor",
  "deviceType": "OXIMETER",
  "connectionSource": "RASPBERRY_PI_GATEWAY",
  "gatewayId": "gateway_001"
}
```

---

# Example - RepoCare Band over Flutter BLE

```json
{
  "deviceName": "RepoCare Band",
  "deviceType": "REPOCARE_BAND",
  "connectionSource": "FLUTTER_BLE",
  "gatewayId": null
}
```

---

# Example - Glucose API Source (`FUTURE`, returns `422` in v1)

```json
{
  "deviceName": "Glucose Source",
  "deviceType": "GLUCOSE_API_SOURCE",
  "connectionSource": "EXTERNAL_API",
  "gatewayId": null
}
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Device name (trimmed, 1–60 characters, no control characters).
- Device type.
- Connection source (`FLUTTER_BLE` or `MANUAL_TEST` in v1).
- Gateway ID (`null` in v1).

Validation errors return `422 Validation failed.` with the field name:

| Field | Message |
|-------|---------|
| deviceName | Device name is required. |
| deviceName | Device name must be at most 60 characters. |
| deviceName | Device name must not contain control characters. |
| deviceType | Device type is not supported. |
| connectionSource | Connection source is not allowed for device registration. |
| gatewayId | Gateway ID must be empty for this connection source. |
- Duplicate device registration.
- Whether the device or source can be linked to the authenticated user.

---

# Notes

- Flutter must not write device records directly to Firestore.
- Flutter must not be the final source of truth for device ownership.
- Backend owns device registration and validation.
- Device registration must not expose credentials, device secrets, or gateway tokens.
- Device data is informational and non-clinical.
