# GetMedicalReportsResponse DTO

## Purpose

Represents the list of medical reports uploaded by the authenticated user.

This DTO is used for the Reports History screen.

Only summary information is returned.

Detailed biomarker information requires the single report details endpoint.

---

# Returned By

```text
GET /api/v1/reports
```

---

# Fields

| Field | Type | Description |
|---------|------|-------------|
| reports | List<MedicalReportSummary> | List of report summaries. |

---

# MedicalReportSummary Fields

| Field | Type | Description |
|---------|------|-------------|
| reportId | String | Unique medical report identifier. |
| reportName | String | User-facing report display name. |
| reportType | String | User-selected expected or primary report type. |
| detectedReportTypes | List<String> | Backend-detected supported panel types. Empty unless processing has identified supported panels. |
| status | String | Current processing status. |
| reportDate | LocalDate | Date when the laboratory report was issued. |
| uploadedAt | Instant | Timestamp when the report was uploaded. |

---

# Upload Report Type Values

Possible `reportType` values:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE
- MIXED

`reportType` is the user's upload expectation. It is not the final detected truth.

---

# Detected Report Type Values

Possible values inside `detectedReportTypes`:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE

`MIXED` must never appear inside `detectedReportTypes`.

---

# Status Values

Possible API-visible values:

- PROCESSING
- COMPLETED
- FAILED
- UNSUPPORTED

No public `MISMATCH`, `QUEUED`, or `RETRYING` status is introduced in v1.

---

# Example

```json
{
  "reports": [
    {
      "reportId": "rep_123456",
      "reportName": "Annual CBC",
      "reportType": "CBC",
      "detectedReportTypes": ["CBC"],
      "status": "COMPLETED",
      "reportDate": "2026-06-20",
      "uploadedAt": "2026-06-20T13:25:11Z"
    },
    {
      "reportId": "rep_789101",
      "reportName": "Chemistry Report",
      "reportType": "MIXED",
      "detectedReportTypes": ["LFT", "KFT", "BLOOD_GLUCOSE"],
      "status": "COMPLETED",
      "reportDate": "2026-07-01",
      "uploadedAt": "2026-07-01T09:10:45Z"
    }
  ]
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Medical reports retrieved successfully.",
  "data": {
    "reports": [
      {
        "reportId": "rep_123456",
        "reportName": "Annual CBC",
        "reportType": "CBC",
        "detectedReportTypes": ["CBC"],
        "status": "COMPLETED",
        "reportDate": "2026-06-20",
        "uploadedAt": "2026-06-20T13:25:11Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Notes

- This DTO does not include biomarkers.
- This DTO does not expose Firebase Storage paths.
- This DTO does not expose raw extracted text.
- This DTO does not expose Firestore document structures.
- Reports should be sorted by `uploadedAt` in descending order.
- Deleted reports are not returned.
- Flutter should use `reportId` to request full report details when the user opens a report.
- Pagination is intentionally not used in the current prototype to keep the API simple.
