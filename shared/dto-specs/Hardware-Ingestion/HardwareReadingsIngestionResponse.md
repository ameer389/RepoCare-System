# HardwareReadingsIngestionResponse DTO

## Purpose

Represents the backend response after receiving a batch of readings from a Raspberry Pi, gateway, or trusted hardware bridge.

This DTO tells the hardware or gateway how many readings were accepted, rejected, or detected as duplicates.

---

# Returned By

```text
POST /api/v1/hardware/readings
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| gatewayId | String | No | Gateway identifier that submitted the batch. |
| syncBatchId | String | No | Batch identifier submitted by the gateway. |
| acceptedCount | Integer | No | Number of readings accepted by backend. |
| rejectedCount | Integer | No | Number of readings rejected by backend. |
| duplicateCount | Integer | No | Number of duplicate readings or items. |
| results | List<HardwareReadingIngestionResult> | No | Per-reading ingestion results. |
| receivedAt | Instant | No | Timestamp when backend received the batch. |

---

# Example - Full Success

```json
{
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
}
```

---

# Example - Partial Acceptance

```json
{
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
}
```

---

# Wrapped API Response Example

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
      }
    ],
    "receivedAt": "2026-07-04T12:00:06Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:00:06Z"
}
```

---

# Notes

- `202 Accepted` may be returned even if some readings are rejected.
- The gateway should inspect `results` to understand item-level status.
- Duplicate readings should not create duplicate Firestore records.
- Backend owns final acceptance and rejection decisions.