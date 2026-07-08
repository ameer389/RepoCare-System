# RetryMedicalReportResponse DTO

## Purpose

Returned after the backend successfully restarts processing for a failed medical report.

This response confirms that the report was accepted for retry and its status has been changed back to `PROCESSING`.

The backend reuses the original uploaded report file stored in Firebase Storage.

No new report is created.

---

# Returned By

```text
POST /api/v1/reports/{reportId}/retry
```

---

# Fields

| Field | Type | Description |
|---------|------|-------------|
| reportId | String | Unique medical report identifier. |
| status | String | Updated processing status after retry starts. |

---

# Status Values

Possible values:

- PROCESSING

---

# Example

```json
{
  "reportId": "rep_123456",
  "status": "PROCESSING"
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Medical report processing restarted successfully.",
  "data": {
    "reportId": "rep_123456",
    "status": "PROCESSING"
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Business Rules

Retry is allowed only when the report status is:

- FAILED

Retry is not allowed when the report status is:

- PROCESSING
- COMPLETED
- UNSUPPORTED

---

# Notes

- Retry does not create a new report.
- Retry reuses the original uploaded file.
- Retry changes the report status to `PROCESSING`.
- Processing continues asynchronously after this response.
- Flutter should show a processing state after retry succeeds.
- Flutter should check the report status later using:

```text
GET /api/v1/reports/{reportId}
```

or:

```text
GET /api/v1/reports
```

- If retry fails during background processing, the report status becomes `FAILED` again.
- Flutter must not access Firebase Storage directly.