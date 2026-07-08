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
| reportType | String | Laboratory report type. |
| status | String | Current processing status. |
| reportDate | LocalDate | Date when the laboratory report was issued. |
| uploadedAt | Instant | Timestamp when the report was uploaded. |

---

# Report Type Values

Possible values:

- CBC
- LFT
- KFT
- Lipid Profile
- Blood Glucose

---

# Status Values

Possible API-visible values:

- PROCESSING
- COMPLETED
- FAILED
- UNSUPPORTED

---

# Example

```json
{
  "reports": [
    {
      "reportId": "rep_123456",
      "reportName": "Annual CBC",
      "reportType": "CBC",
      "status": "COMPLETED",
      "reportDate": "2026-06-20",
      "uploadedAt": "2026-06-20T13:25:11Z"
    },
    {
      "reportId": "rep_789101",
      "reportName": "Lipid Profile - July",
      "reportType": "Lipid Profile",
      "status": "PROCESSING",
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
- This DTO does not expose raw OCR text.
- This DTO does not expose Firestore document structures.
- Reports should be sorted by `uploadedAt` in descending order.
- Deleted reports are not returned.
- Flutter should use `reportId` to request full report details when the user opens a report.
- Pagination is intentionally not used in the current prototype to keep the API simple.