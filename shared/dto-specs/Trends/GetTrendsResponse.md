# GetTrendsResponse DTO

## Purpose

Represents all available trend data returned for the authenticated user.

This DTO is used by Flutter to display the Trends screen.

It may include biomarker trends, sensor trends, health score trend, and short non-diagnostic trend insights.

---

# Returned By

```text
GET /api/v1/trends
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| biomarkerTrends | List<TrendResponse> | No | Trends generated from structured biomarkers inside processed reports. |
| sensorTrends | List<TrendResponse> | No | Trends generated from normalized sensor readings. |
| healthScoreTrend | TrendResponse | No | Health score trend when available, or empty trend when not enough data exists. |
| trendInsights | List<TrendInsightResponse> | No | Short informational trend explanations. |
| generatedAt | Instant | No | Timestamp when this trends response was generated. |

---

# Example

```json
{
  "biomarkerTrends": [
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
  ],
  "sensorTrends": [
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
  ],
  "healthScoreTrend": {
    "trendId": "trend_health_score",
    "category": "HEALTH_SCORE",
    "name": "Health Score",
    "code": "healthScore",
    "unit": "score",
    "direction": "UNKNOWN",
    "points": []
  },
  "trendInsights": [
    {
      "insightId": "trend_insight_001",
      "title": "Glucose trend",
      "message": "Your glucose values appear to increase across the latest available reports. This is informational and should be reviewed with a healthcare professional if you are concerned.",
      "relatedTrendId": "trend_glucose_reports",
      "severity": "MEDIUM"
    }
  ],
  "generatedAt": "2026-07-04T12:40:00Z"
}
```

---

# Empty Example

```json
{
  "biomarkerTrends": [],
  "sensorTrends": [],
  "healthScoreTrend": {
    "trendId": "trend_health_score",
    "category": "HEALTH_SCORE",
    "name": "Health Score",
    "code": "healthScore",
    "unit": "score",
    "direction": "UNKNOWN",
    "points": []
  },
  "trendInsights": [
    {
      "insightId": "trend_insight_empty",
      "title": "Not enough data",
      "message": "There is not enough data yet to identify health trends.",
      "relatedTrendId": null,
      "severity": "LOW"
    }
  ],
  "generatedAt": "2026-07-04T12:40:00Z"
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Trends retrieved successfully.",
  "data": {
    "biomarkerTrends": [],
    "sensorTrends": [],
    "healthScoreTrend": {
      "trendId": "trend_health_score",
      "category": "HEALTH_SCORE",
      "name": "Health Score",
      "code": "healthScore",
      "unit": "score",
      "direction": "UNKNOWN",
      "points": []
    },
    "trendInsights": [
      {
        "insightId": "trend_insight_empty",
        "title": "Not enough data",
        "message": "There is not enough data yet to identify health trends.",
        "relatedTrendId": null,
        "severity": "LOW"
      }
    ],
    "generatedAt": "2026-07-04T12:40:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:40:00Z"
}
```

---

# Notes

- Flutter must not generate this DTO locally.
- Flutter must not read Firestore directly.
- Backend generates trends from processed and validated data.
- Trends are read-only from Flutter's perspective.
- Trends are informational and non-diagnostic.
- Missing data should return empty lists or `UNKNOWN` direction.
- The backend must not invent missing values.