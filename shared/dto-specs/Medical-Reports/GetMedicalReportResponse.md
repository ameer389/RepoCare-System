# GetMedicalReportResponse DTO

## Purpose

Represents the complete details of a single medical report.

This DTO is used when the authenticated user opens one report from the Reports History screen.

It returns report metadata and extracted biomarkers when available.

If the report is still being processed, the response may return metadata with an empty or unavailable biomarkers list.

---

# Returned By

```text
GET /api/v1/reports/{reportId}
```

---

# Fields

| Field | Type | Description |
|---------|------|-------------|
| reportId | String | Unique medical report identifier. |
| reportName | String | User-facing report display name. |
| reportType | String | Laboratory report type. |
| status | String | Current processing status. |
| reportDate | LocalDate | Date when the laboratory report was issued. |
| uploadedAt | Instant | Timestamp when the report was uploaded. |
| processedAt | Instant | Timestamp when processing completed. |
| biomarkers | List<BiomarkerResponse> | Extracted biomarkers. |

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

# Biomarker Values

Each item inside `biomarkers` follows:

```text
shared/dto-specs/Medical-Reports/BiomarkerResponse.md
```

---

# Example - Completed Report

```json
{
  "reportId": "rep_123456",
  "reportName": "Annual CBC",
  "reportType": "CBC",
  "status": "COMPLETED",
  "reportDate": "2026-06-20",
  "uploadedAt": "2026-06-20T13:25:11Z",
  "processedAt": "2026-06-20T13:26:05Z",
  "biomarkers": [
    {
      "displayName": "Hemoglobin",
      "code": "HGB",
      "value": 14.2,
      "unit": "g/dL",
      "referenceMin": 13.0,
      "referenceMax": 17.0,
      "flag": "NORMAL"
    },
    {
      "displayName": "White Blood Cells",
      "code": "WBC",
      "value": 7.1,
      "unit": "10³/uL",
      "referenceMin": 4.0,
      "referenceMax": 10.0,
      "flag": "NORMAL"
    }
  ]
}
```

---

# Example - Processing Report

```json
{
  "reportId": "rep_123456",
  "reportName": "Annual CBC",
  "reportType": "CBC",
  "status": "PROCESSING",
  "reportDate": "2026-06-20",
  "uploadedAt": "2026-06-20T13:25:11Z",
  "processedAt": null,
  "biomarkers": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Medical report retrieved successfully.",
  "data": {
    "reportId": "rep_123456",
    "reportName": "Annual CBC",
    "reportType": "CBC",
    "status": "COMPLETED",
    "reportDate": "2026-06-20",
    "uploadedAt": "2026-06-20T13:25:11Z",
    "processedAt": "2026-06-20T13:26:05Z",
    "biomarkers": [
      {
        "displayName": "Hemoglobin",
        "code": "HGB",
        "value": 14.2,
        "unit": "g/dL",
        "referenceMin": 13.0,
        "referenceMax": 17.0,
        "flag": "NORMAL"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Notes

- This DTO does not expose Firebase Storage paths.
- This DTO does not expose raw OCR text.
- This DTO does not expose Firestore document structures.
- This DTO does not expose internal processing metadata.
- This DTO does not expose AI provider details.
- `processedAt` is `null` when the report is still processing, failed before completion, or unsupported before completion.
- `biomarkers` is returned only as client-facing structured data.
- Missing biomarkers may appear with `null` values according to the predefined report schema.
- Biomarker flags are informational only and must not be treated as medical diagnosis.