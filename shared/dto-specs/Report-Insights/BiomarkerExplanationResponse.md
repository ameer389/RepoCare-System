# BiomarkerExplanationResponse DTO

## Purpose

Represents the plain-language explanation of one measured biomarker inside a report insight: what the test measures (`about`) and what this result can be related to (`meaning`).

This DTO is returned as part of `ReportInsightResponse`.

The explanation is informational only and must not be treated as a diagnosis.

---

# Used By

```text
ReportInsightResponse.biomarkerExplanations
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| code | String | No | Standard biomarker code from the Medical Report. |
| displayName | String | No | User-facing biomarker name from the Medical Report (English catalog name in V1, also in Arabic responses). |
| flag | String | Yes | Medical Report flag: `LOW`, `NORMAL`, `HIGH`, or `null`. Copied, never recalculated. |
| about | String | No | What the test measures, in the response language. |
| meaning | String | No | What this result can be related to, in the response language. |

---

# How meaning is chosen

Result with a reference range from the report:

| flag | meaning |
|------|---------|
| `LOW` | The biomarker's low text, or the shared "outside the range" text when it has none. |
| `HIGH` | The biomarker's high text, or the shared "outside the range" text when it has none. |
| `NORMAL` | The shared normal text. |
| `null` | The shared "no comparison" text. |

When the report had no range and the value was flagged against a standard reference range, `meaning` starts with the shared note "Your report does not include a reference range for this result, so it was compared with a standard reference range." followed by the low/high text, or "It is within that range." / "It is outside that range. …".

A `null` flag always uses the shared "no comparison" text. Full rules: `shared/domain/report-insights.md`.

---

# Example

```json
{
  "code": "HGB",
  "displayName": "Hemoglobin",
  "flag": "LOW",
  "about": "Hemoglobin is a protein in red blood cells that carries oxygen from your lungs to the rest of your body.",
  "meaning": "A low hemoglobin can be related to anemia, which has many possible causes, such as low iron or vitamin B12, blood loss, or some long-term conditions. Your doctor can tell you what it means for you."
}
```

# Example - Standard reference range

```json
{
  "code": "TOTAL_CHOLESTEROL",
  "displayName": "Total Cholesterol",
  "flag": "HIGH",
  "about": "Total cholesterol is the amount of all the cholesterol in your blood, including LDL and HDL. Your body needs some cholesterol, but too much can build up in blood vessels.",
  "meaning": "Your report does not include a reference range for this result, so it was compared with a standard reference range. A high total cholesterol can be related to a diet high in saturated fat, excess weight, low physical activity, smoking, or family history. Over time, high cholesterol can raise the risk of heart disease. Your doctor can tell you what it means for you."
}
```

# Example - No comparison possible

```json
{
  "code": "EGFR",
  "displayName": "Estimated Glomerular Filtration Rate",
  "flag": null,
  "about": "eGFR estimates how well your kidneys filter your blood. It is calculated from your creatinine level together with your age and sex.",
  "meaning": "This result has no reference range it can be compared with, so it is shown without a comparison."
}
```

---

# Notes

- One item per measured biomarker, in report display order (panel order, then `order`).
- Texts never restate values, units, or ranges.
- This DTO must not diagnose the user or prescribe treatment.
- Full biomarker details (value, comparator, unit, range) remain inside the Medical Reports feature.
