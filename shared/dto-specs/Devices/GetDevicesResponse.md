# GetDevicesResponse DTO

## Purpose

Represents the list of connected devices or external data sources returned for the authenticated user.

This DTO is used by Flutter to display the Connected Devices screen.

---

# Returned By

```text
GET /api/v1/devices
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| devices | List<DeviceResponse> | No | List of devices linked to the authenticated user. |

---

# Sorting

Default sorting:

```text
updatedAt descending
```

This means recently updated or recently synced devices appear first.

---

# Example

```json
{
  "devices": [
    {
      "deviceId": "dev_001",
      "deviceName": "Oximeter Sensor",
      "deviceType": "OXIMETER",
      "connectionSource": "RASPBERRY_PI_GATEWAY",
      "gatewayId": "gateway_001",
      "status": "SYNCED",
      "batteryLevel": 82,
      "lastSyncAt": "2026-07-04T12:00:00Z",
      "createdAt": "2026-07-01T10:00:00Z",
      "updatedAt": "2026-07-04T12:00:00Z"
    },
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
  ]
}
```

---

# Empty Example

```json
{
  "devices": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Devices retrieved successfully.",
  "data": {
    "devices": [
      {
        "deviceId": "dev_001",
        "deviceName": "Oximeter Sensor",
        "deviceType": "OXIMETER",
        "connectionSource": "RASPBERRY_PI_GATEWAY",
        "gatewayId": "gateway_001",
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

---

# Notes

- This DTO returns devices that belong to the authenticated user only.
- Flutter must not read device records directly from Firestore.
- Flutter must not expose device secrets, gateway tokens, or credentials.
- Backend owns device ownership validation.
- Device data is informational and non-clinical.