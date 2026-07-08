# HardwareReadingsIngestionRequest DTO

## Purpose

Represents a batch of sensor readings sent from a Raspberry Pi, gateway, or trusted hardware bridge to the backend.

This DTO is used by the Hardware Team and Backend Team.

Flutter must not use this DTO.

Gateway authentication is handled using a backend-controlled gateway token.

---

# Used By

```text
POST /api/v1/hardware/readings
```

---

# Authentication

This DTO requires gateway authentication.

Required header:

```text
X-Gateway-Token: <Gateway Token>
```

This endpoint does not use Firebase user authentication.

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| gatewayId | String | Yes | Gateway identifier registered or recognized by the backend. |
| syncBatchId | String | Yes | Unique batch identifier for duplicate detection. |
| source | String | Yes | Source of the readings. Usually `RASPBERRY_PI_GATEWAY`. |
| sentAt | Instant | Yes | Timestamp when the gateway sent the batch. |
| readings | List<HardwareReadingItem> | Yes | List of readings included in the batch. |

---

# Source Values

Expected value for this DTO:

```text
RASPBERRY_PI_GATEWAY
```

Other values may be rejected unless explicitly approved by backend rules.

---

# Example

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

# Validation Rules

The backend validates:

- Gateway token.
- Gateway identity.
- Gateway authorization.
- Gateway-to-user mapping.
- Sync batch ID.
- Duplicate batch detection.
- Reading list is not empty.
- Reading item format.
- Payload size.
- Source value.

---

# Notes

- Hardware must not write directly to Firestore.
- Hardware must not receive Firebase service account credentials.
- Gateway token must not be stored in Flutter.
- Gateway token must not be committed to GitHub.
- Backend owns validation, normalization, quality evaluation, and persistence.
- Sensor readings are informational and non-clinical.