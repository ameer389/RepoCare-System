# TrendResponse DTO

Represents one computed biomarker, sensor, or Health Score trend.

## Fields

| Field | Type | Nullable | Description |
| --- | --- | --- | --- |
| trendId | String | No | Deterministic computed identifier; not a Firestore document ID. |
| category | String | No | `BIOMARKER`, `SENSOR`, or `HEALTH_SCORE`. |
| name | String | No | User-facing name. |
| code | String | No | Canonical biomarker, reading, or score code. |
| unit | String | Yes | Main normalized unit. |
| direction | String | No | `INCREASING`, `DECREASING`, `STABLE`, `FLUCTUATING`, or `UNKNOWN`. |
| points | List<TrendPointResponse> | No | At least two eligible returned points in ascending date order. |
| summary | TrendSummaryResponse | No | Exactly one deterministic, non-AI summary for this trend. |

## Rules

- IDs follow stable forms such as `biomarker:LDL`, `sensor:heartRate`, and `health-score:overall`.
- Two usable points always produce `UNKNOWN` direction.
- Three or more usable points may produce direction using multi-point behavior and a non-clinical tolerance.
- Direction is calculated after date filters and the per-trend limit.
- Backend ordering may be deterministic but must not imply medical priority.
- `summary` is not a Report Insight and has no severity.

## Example

```json
{
  "trendId": "sensor:heartRate",
  "category": "SENSOR",
  "name": "Heart Rate",
  "code": "heartRate",
  "unit": "bpm",
  "direction": "STABLE",
  "points": [
    {
      "value": 78,
      "unit": "bpm",
      "recordedDate": "2026-07-02",
      "sourceType": "SENSOR_READING",
      "sourceId": "daily_001",
      "flag": null,
      "quality": "VALID"
    },
    {
      "value": 79,
      "unit": "bpm",
      "recordedDate": "2026-07-03",
      "sourceType": "SENSOR_READING",
      "sourceId": "daily_002",
      "flag": null,
      "quality": "VALID"
    },
    {
      "value": 78,
      "unit": "bpm",
      "recordedDate": "2026-07-04",
      "sourceType": "SENSOR_READING",
      "sourceId": "daily_003",
      "flag": null,
      "quality": "VALID"
    }
  ],
  "summary": {
    "title": "Heart rate pattern",
    "message": "The available daily heart rate points are stable within the direction tolerance."
  }
}
```
