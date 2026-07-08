# UploadMedicalReportResponse DTO

## Purpose

Returned immediately after a medical report has been uploaded successfully.

This response confirms that the backend accepted the file, stored it, created the report record, and started asynchronous processing.

It does not contain extracted biomarkers because processing continues in the background.

---

# Returned By

```text
POST /api/v1/reports
```

---

# Fields

| Field | Type | Description |
|---------|------|-------------|
| reportId | String | Unique medical report identifier. |
| status | String | Initial processing status. |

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
  "message": "Medical report uploaded successfully.",
  "data": {
    "reportId": "rep_123456",
    "status": "PROCESSING"
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Notes

- This response means the upload request succeeded.
- This response does not mean OCR processing is completed.
- Flutter should show a processing state after receiving this response.
- Flutter should use `reportId` to fetch report status later.
- Flutter can check status through:

```text
GET /api/v1/reports/{reportId}
```

or:

```text
GET /api/v1/reports
```

- Extracted biomarkers are returned only after the report status becomes `COMPLETED`.