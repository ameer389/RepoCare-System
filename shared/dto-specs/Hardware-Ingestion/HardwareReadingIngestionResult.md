# HardwareReadingIngestionResult DTO

## Purpose

Represents the result of processing one reading item inside a hardware ingestion batch.

This DTO is returned inside `HardwareReadingsIngestionResponse`.

It helps the gateway know whether each reading was accepted, rejected, or detected as duplicate.

---

# Used By

```text
HardwareReadingsIngestionResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| deviceId | String | No | Device identifier that produced the reading. |
| readingType | String | No | Type of reading submitted. |
| status | String | No | Ingestion result status. |
| readingId | String | Yes | Backend-created reading identifier if accepted. |
| message | String | No | Human-readable processing result message. |

---

# Status Values

Possible values:

- ACCEPTED
- REJECTED
- DUPLICATE

---

# Status Meaning

| Status | Meaning |
|--------|---------|
| ACCEPTED | Reading passed validation and was accepted. |
| REJECTED | Reading failed validation and was not accepted. |
| DUPLICATE | Reading or batch item was already received. |

---

# Example - Accepted

```json
{
  "deviceId": "dev_001",
  "readingType": "spo2",
  "status": "ACCEPTED",
  "readingId": "reading_001",
  "message": "Reading accepted."
}
```

---

# Example - Rejected

```json
{
  "deviceId": "dev_002",
  "readingType": "heartRate",
  "status": "REJECTED",
  "readingId": null,
  "message": "Invalid heart rate value."
}
```

---

# Example - Duplicate

```json
{
  "deviceId": "dev_001",
  "readingType": "spo2",
  "status": "DUPLICATE",
  "readingId": "reading_001",
  "message": "Reading already received."
}
```

---

# Notes

- `readingId` is returned only when available.
- Rejected readings usually have `readingId` as null.
- Duplicate readings may return the existing `readingId` when available.
- Hardware should use this result for debugging and retry behavior.
- Backend owns validation and duplicate detection.