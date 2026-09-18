# RegisterDeviceRequest DTO

## Purpose

Represents a request from Flutter to register or link a device or external data source to the authenticated user.

This DTO is primarily used for Flutter BLE devices and may also support optional gateway-connected devices or external API sources.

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
| deviceName | String | Yes | User-facing device name. |
| deviceType | String | Yes | Type of device or data source. |
| connectionSource | String | Yes | How the device/source connects to RepoCare. |
| gatewayId | String | No | Raspberry Pi or gateway identifier when applicable. |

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

Possible values:

- RASPBERRY_PI_GATEWAY
- FLUTTER_BLE
- EXTERNAL_API
- MANUAL_TEST
- UNKNOWN

---

# Example - Gateway Device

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

# Example - Glucose API Source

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
- Device name.
- Device type.
- Connection source.
- Gateway ID when `connectionSource` is `RASPBERRY_PI_GATEWAY`.
- Duplicate device registration.
- Whether the device or source can be linked to the authenticated user.

---

# Notes

- Flutter must not write device records directly to Firestore.
- Flutter must not be the final source of truth for device ownership.
- Backend owns device registration and validation.
- Device registration must not expose credentials, device secrets, or gateway tokens.
- Device data is informational and non-clinical.
