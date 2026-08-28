# GetMedicalReportResponse DTO

## Purpose

Represents the complete details of a single medical report.

This DTO is used when the authenticated user opens one report from the Reports History screen.

It returns report metadata and extracted biomarkers when available.

If the report is still being processed, the response may return metadata with an empty biomarkers list.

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
| reportType | String | User-selected expected or primary report type. |
| detectedReportTypes | List<String> | Backend-detected supported panel types. Empty unless processing has identified supported panels. |
| status | String | Current processing status. |
| reportDate | LocalDate | Date when the laboratory report was issued. |
| uploadedAt | Instant | Timestamp when the report was uploaded. |
| processedAt | Instant | Timestamp when processing completed. |
| biomarkers | List<BiomarkerResponse> | Client-facing structured biomarkers. |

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
  "detectedReportTypes": ["CBC"],
  "status": "COMPLETED",
  "reportDate": "2026-06-20",
  "uploadedAt": "2026-06-20T13:25:11Z",
  "processedAt": "2026-06-20T13:26:05Z",
  "biomarkers": [
    {
      "code": "HGB",
      "displayName": "Hemoglobin",
      "panelType": "CBC",
      "value": 14.2,
      "valueComparator": "EQ",
      "unit": "g/dL",
      "referenceMin": 13.0,
      "referenceMax": 17.0,
      "referenceRule": "RANGE",
      "flag": "NORMAL",
      "order": 1
    }
  ]
}
```

---

# Example - Mixed Processed Report

```json
{
  "reportId": "rep_789101",
  "reportName": "Chemistry Report",
  "reportType": "MIXED",
  "detectedReportTypes": ["LFT", "KFT", "BLOOD_GLUCOSE"],
  "status": "COMPLETED",
  "reportDate": "2026-07-01",
  "uploadedAt": "2026-07-01T09:10:45Z",
  "processedAt": "2026-07-01T09:12:10Z",
  "biomarkers": [
    {
      "code": "ALT",
      "displayName": "Alanine Aminotransferase",
      "panelType": "LFT",
      "value": 32.0,
      "valueComparator": "EQ",
      "unit": "U/L",
      "referenceMin": 7.0,
      "referenceMax": 55.0,
      "referenceRule": "RANGE",
      "flag": "NORMAL",
      "order": 1
    },
    {
      "code": "CREATININE",
      "displayName": "Creatinine",
      "panelType": "KFT",
      "value": 0.91,
      "valueComparator": "EQ",
      "unit": "mg/dL",
      "referenceMin": 0.74,
      "referenceMax": 1.35,
      "referenceRule": "RANGE",
      "flag": "NORMAL",
      "order": 1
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
  "detectedReportTypes": [],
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
    "detectedReportTypes": ["CBC"],
    "status": "COMPLETED",
    "reportDate": "2026-06-20",
    "uploadedAt": "2026-06-20T13:25:11Z",
    "processedAt": "2026-06-20T13:26:05Z",
    "biomarkers": [
      {
        "code": "HGB",
        "displayName": "Hemoglobin",
        "panelType": "CBC",
        "value": 14.2,
        "valueComparator": "EQ",
        "unit": "g/dL",
        "referenceMin": 13.0,
        "referenceMax": 17.0,
        "referenceRule": "RANGE",
        "flag": "NORMAL",
        "order": 1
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
- This DTO does not expose raw extracted text.
- This DTO does not expose extraction provider metadata.
- This DTO does not expose Firestore document structures.
- This DTO does not expose internal processing metadata.
- This DTO does not expose AI provider details.
- `processedAt` is `null` when the report is still processing, failed before completion, or unsupported before completion.
- `biomarkers` is returned only as client-facing structured data.
- Missing biomarkers may appear with `null` values according to backend-detected panel schemas.
- The user-selected `reportType` must not cause null-filled biomarkers for a panel that backend detection did not identify.
- Biomarker flags are informational only and must not be treated as medical diagnosis.
