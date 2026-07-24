# TrendResponse DTO

## Purpose

Represents one complete health trend returned to Flutter.

A trend contains metadata, trend direction, and a list of time-based points.

This DTO may represent a biomarker trend, sensor trend, or health score trend.

---

# Used By

```text
GetTrendsResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| trendId | String | No | Unique trend identifier. |
| category | String | No | Trend category. |
| name | String | No | User-facing trend name. |
| code | String | No | Internal or standard code for the trend item. |
| unit | String | Yes | Main unit used for the trend. |
| direction | String | No | Simple trend direction label. |
| points | List<TrendPointResponse> | No | Time-based values inside the trend. |

---

# Category Values

Possible values:

- BIOMARKER
- SENSOR
- HEALTH_SCORE

---

# Direction Values

Possible values:

- INCREASING
- DECREASING
- STABLE
- FLUCTUATING
- UNKNOWN

---

# Example - Biomarker Trend

```json
{
  "trendId": "trend_glucose_reports",
  "category": "BIOMARKER",
  "name": "Glucose",
  "code": "GLUCOSE",
  "unit": "mg/dL",
  "direction": "INCREASING",
  "points": [
    {
      "label": "Report 1",
      "value": 95,
      "unit": "mg/dL",
      "recordedAt": "2026-06-01T00:00:00Z",
      "sourceType": "MEDICAL_REPORT",
      "sourceId": "rep_001",
      "flag": "NORMAL",
      "quality": "VALID"
    },
    {
      "label": "Report 2",
      "value": 112,
      "unit": "mg/dL",
      "recordedAt": "2026-07-01T00:00:00Z",
      "sourceType": "MEDICAL_REPORT",
      "sourceId": "rep_002",
      "flag": "HIGH",
      "quality": "VALID"
    }
  ]
}
```

---

# Example - Sensor Trend

```json
{
  "trendId": "trend_heart_rate",
  "category": "SENSOR",
  "name": "Heart Rate",
  "code": "heartRate",
  "unit": "bpm",
  "direction": "STABLE",
  "points": [
    {
      "label": "Reading 1",
      "value": 78,
      "unit": "bpm",
      "recordedAt": "2026-07-04T12:00:00Z",
      "sourceType": "SENSOR_READING",
      "sourceId": "reading_001",
      "flag": null,
      "quality": "VALID"
    }
  ]
}
```

---

# Example - Empty Health Score Trend

```json
{
  "trendId": "trend_health_score",
  "category": "HEALTH_SCORE",
  "name": "Health Score",
  "code": "healthScore",
  "unit": "score",
  "direction": "UNKNOWN",
  "points": []
}
```

---

# Notes

- `direction` is informational only.
- `direction` must not be treated as a medical diagnosis.
- Empty `points` means not enough data is available.
- Backend generates trend points and direction.
- Flutter displays this DTO but must not calculate it as the source of truth.