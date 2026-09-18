# ReportInsightResponse DTO

## Purpose

Represents a backend-generated insight for one processed medical report.

This DTO provides a non-diagnostic summary, abnormal findings, and recommended follow-up text.

Flutter reads this DTO through backend APIs only.

Flutter must not create or update report insights directly.

---

# Returned By

```text
GET /api/v1/reports/{reportId}/insight
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| insightId | String | No | Unique report insight identifier. |
| reportId | String | No | Related medical report identifier. |
| summary | String | No | User-facing report insight summary. |
| abnormalFindings | List<AbnormalFindingResponse> | No | Biomarkers or findings that may need attention. |
| recommendedFollowUp | String | Yes | Safe non-diagnostic follow-up message. |
| riskLevel | String | No | **Deprecated compatibility field.** Coordinated removal is required because current backend and AI-branch code consume it. Do not use it to generate Health Alerts. |
| generatedAt | Instant | No | Timestamp when the insight was generated. |
| updatedAt | Instant | No | Timestamp when the insight was last updated. |

---

# Transitional riskLevel values

Possible values:

- LOW
- MEDIUM
- HIGH
- UNKNOWN

The approved target shape removes this field; Health Alerts owns attention severity. It remains only until backend, Flutter, and AI consumers can migrate together.

---

# Example

```json
{
  "insightId": "insight_001",
  "reportId": "rep_123456",
  "summary": "Your latest CBC report contains several blood-related biomarkers. Some values are within the reference range, while a few may need attention.",
  "abnormalFindings": [
    {
      "biomarkerCode": "GLUCOSE",
      "displayName": "Glucose",
      "flag": "HIGH",
      "message": "Glucose is above the reference range in this report."
    }
  ],
  "recommendedFollowUp": "Review this result with a healthcare professional if you are concerned or if the value remains high in future reports.",
  "riskLevel": "MEDIUM",
  "generatedAt": "2026-07-04T12:30:00Z",
  "updatedAt": "2026-07-04T12:30:00Z"
}
```

---

# Example - No Abnormal Findings

```json
{
  "insightId": "insight_002",
  "reportId": "rep_222222",
  "summary": "The available structured values in this report appear to be within the expected reference ranges.",
  "abnormalFindings": [],
  "recommendedFollowUp": "Continue reviewing your reports with a healthcare professional when needed.",
  "riskLevel": "LOW",
  "generatedAt": "2026-07-04T12:30:00Z",
  "updatedAt": "2026-07-04T12:30:00Z"
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Report insight retrieved successfully.",
  "data": {
    "insightId": "insight_001",
    "reportId": "rep_123456",
    "summary": "Your latest CBC report contains several blood-related biomarkers. Some values are within the reference range, while a few may need attention.",
    "abnormalFindings": [
      {
        "biomarkerCode": "GLUCOSE",
        "displayName": "Glucose",
        "flag": "HIGH",
        "message": "Glucose is above the reference range in this report."
      }
    ],
    "recommendedFollowUp": "Review this result with a healthcare professional if you are concerned or if the value remains high in future reports.",
    "riskLevel": "MEDIUM",
    "generatedAt": "2026-07-04T12:30:00Z",
    "updatedAt": "2026-07-04T12:30:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:30:00Z"
}
```

---

# Notes

- Flutter must not generate this DTO locally.
- Flutter must not write report insights directly to Firestore.
- Backend generates report insights from processed report data and structured biomarkers.
- Only biomarkers whose accepted Medical Report flag is `LOW` or `HIGH` may appear in `abnormalFindings`.
- Normal, null, or unclassified values must not be invented as abnormal.
- When no abnormal findings exist, `summary` should still explain available normal values in plain language.
- Report Insights must not recalculate values, references, or flags.
- This DTO must not expose raw extracted text.
- This DTO must not expose Firebase Storage paths.
- This DTO must not expose raw AI provider responses.
- This DTO must not diagnose disease.
- This DTO must not prescribe treatment.
- This DTO is informational and non-diagnostic.
