# DeviceResponse DTO

## Purpose

Represents one connected device or external data source returned to Flutter.

This DTO is used by Flutter to display connected devices, device details, sync status, and device health.

Device data is informational only and must not be treated as clinical monitoring.

---

# Returned By

```text
GET /api/v1/devices
GET /api/v1/devices/{deviceId}
POST /api/v1/devices/register
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| deviceId | String | No | Unique device identifier. |
| deviceName | String | No | User-facing device name. |
| deviceType | String | No | Type of device or data source. |
| connectionSource | String | No | How the device/source connects to RepoCare. |
| gatewayId | String | Yes | Related gateway identifier when applicable. |
| status | String | No | Current device status. |
| batteryLevel | Integer | Yes | Battery percentage from 0 to 100 when available. |
| lastSyncAt | Instant | Yes | Latest successful sync timestamp. |
| createdAt | Instant | No | Timestamp when the device was registered. |
| updatedAt | Instant | No | Timestamp when the device record was last updated. |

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

# Device Status Values

Possible values:

- CONNECTED
- SYNCED
- DISCONNECTED
- LOW_BATTERY
- UNKNOWN

---

# Example

```json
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
```

---

# Example - Glucose API Source

```json
{
  "deviceId": "glucose_api_001",
  "deviceName": "Glucose Source",
  "deviceType": "GLUCOSE_API_SOURCE",
  "connectionSource": "EXTERNAL_API",
  "gatewayId": null,
  "status": "SYNCED",
  "batteryLevel": null,
  "lastSyncAt": "2026-07-04T08:30:00Z",
  "createdAt": "2026-07-01T10:00:00Z",
  "updatedAt": "2026-07-04T08:30:00Z"
}
```

---

# Notes

- Flutter displays this DTO only.
- Flutter must not calculate device status as the source of truth.
- Backend owns device status and ownership validation.
- Battery level may be null if the device or source does not report battery.
- Gateway ID may be null for Flutter BLE or external API sources.
- This DTO must not expose device secrets, gateway tokens, or credentials.
