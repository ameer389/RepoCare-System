# TrendSummaryResponse DTO

Represents the deterministic, non-AI explanation nested in one `TrendResponse`.

This concept is separate from Report Insights and Health Alerts.

## Fields

| Field | Type | Nullable | Description |
| --- | --- | --- | --- |
| title | String | No | Short user-facing title for this trend. |
| message | String | No | Deterministic, non-diagnostic explanation based only on the returned trend. |

## Example

```json
{
  "title": "LDL history",
  "message": "Two LDL results are available. More usable dates are needed to determine a direction."
}
```

## Rules

- Exactly one `TrendSummaryResponse` belongs to every returned `TrendResponse`.
- Empty API states do not create a fake summary.
- There is no `summaryId`, `relatedTrendId`, or severity.
- The summary must not diagnose, prescribe, or make a global Health Summary interpretation.
- AI is not used to generate Trend summaries in v1.
