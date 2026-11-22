# GetTrendsResponse DTO

## Status

- `GET /api/v1/trends`: `IMPLEMENTED` on `main` for BIOMARKER v1 (deterministic backend aggregation, no AI, no Trends collection).
- `SENSOR` trends: `IMPLEMENTED`, computed on read from daily averages of `VALID` `heartRate`, `spo2`, and `bodyTemperature` readings (see `shared/domain/trends.md`, Sensor trends).
- `healthScoreTrend` returns `null` until Trends reads the Health Summary score history.

Returned by `GET /api/v1/trends`.

## Fields

| Field | Type | Nullable | Description |
| --- | --- | --- | --- |
| biomarkerTrends | List<TrendResponse> | No | Eligible Medical Report biomarker trends. |
| sensorTrends | List<TrendResponse> | No | Eligible processed daily sensor trends. |
| healthScoreTrend | TrendResponse | Yes | Health Score trend, or `null` when fewer than two usable daily history points of the current `scoreVersion` exist. |
| generatedAt | Instant | No | Time the response was computed. |

There is no top-level `trendInsights` or `trendSummaries` field. Each returned `TrendResponse` contains exactly one nested `summary`.

## Example

```json
{
  "biomarkerTrends": [
    {
      "trendId": "biomarker:LDL",
      "category": "BIOMARKER",
      "name": "LDL Cholesterol",
      "code": "LDL",
      "unit": "mg/dL",
      "direction": "UNKNOWN",
      "points": [
        {
          "value": 112,
          "unit": "mg/dL",
          "recordedDate": "2026-06-01",
          "sourceType": "MEDICAL_REPORT",
          "sourceId": "rep_001",
          "flag": "NORMAL",
          "quality": null
        },
        {
          "value": 118,
          "unit": "mg/dL",
          "recordedDate": "2026-07-01",
          "sourceType": "MEDICAL_REPORT",
          "sourceId": "rep_002",
          "flag": "HIGH",
          "quality": null
        }
      ],
      "summary": {
        "title": "LDL history",
        "message": "Two LDL results are available. More usable dates are needed to determine a direction."
      }
    }
  ],
  "sensorTrends": [],
  "healthScoreTrend": null,
  "generatedAt": "2026-09-19T09:00:00Z"
}
```

## Empty and filtered shape

```json
{
  "biomarkerTrends": [],
  "sensorTrends": [],
  "healthScoreTrend": null,
  "generatedAt": "2026-09-19T09:00:00Z"
}
```

An optional category filter does not remove fields: unrelated lists remain `[]` and unrelated singular data remains `null`.

## Notes

- Zero or one usable point does not produce a `TrendResponse`.
- Two usable points produce `direction = UNKNOWN`.
- Missing data must not produce fake trends or summaries.
- Flutter must not generate this DTO from direct Firestore access.
