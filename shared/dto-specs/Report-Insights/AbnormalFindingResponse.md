# AbnormalFindingResponse DTO

## Purpose

Represents one measured biomarker flagged outside its reference range inside a report insight.

This DTO is returned as part of `ReportInsightResponse`.

The finding is informational only and must not be treated as a diagnosis.

---

# Used By

```text
ReportInsightResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| biomarkerCode | String | No | Standard biomarker code. |
| displayName | String | No | User-facing biomarker name (English catalog name in V1). |
| flag | String | No | Medical Report flag: `LOW` or `HIGH`. |
| message | String | No | The same text as the biomarker's `meaning` in `biomarkerExplanations`, in the response language. |

---

# Flag Values

Possible values:

- LOW
- HIGH

`NORMAL`, null, or unclassified biomarkers must not appear in `abnormalFindings`.

---

# Example

```json
{
  "biomarkerCode": "HGB",
  "displayName": "Hemoglobin",
  "flag": "LOW",
  "message": "A low hemoglobin can be related to anemia, which has many possible causes, such as low iron or vitamin B12, blood loss, or some long-term conditions. Your doctor can tell you what it means for you."
}
```

---

# Notes

- Findings appear in report display order (panel order, then `order`).
- This DTO must not diagnose the user.
- This DTO must not prescribe treatment.
- This DTO explains report findings in simple informational language.
- Full biomarker details remain inside the Medical Reports feature.
