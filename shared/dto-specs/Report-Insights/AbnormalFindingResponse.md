# AbnormalFindingResponse DTO

## Purpose

Represents one abnormal or attention-needed biomarker finding inside a report insight.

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
| displayName | String | No | User-facing biomarker name. |
| flag | String | No | Biomarker flag. |
| message | String | No | User-facing explanation of the finding. |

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
  "biomarkerCode": "GLUCOSE",
  "displayName": "Glucose",
  "flag": "HIGH",
  "message": "Glucose is above the reference range in this report."
}
```

---

# Notes

- This DTO must not diagnose the user.
- This DTO must not prescribe treatment.
- This DTO explains report findings in simple informational language.
- Full biomarker details remain inside the Medical Reports feature.
