# Trends API Contract

## Overview

The Trends module allows authenticated users to view time-based health patterns from their available RepoCare data.

Trends are generated from processed medical reports, structured biomarkers, normalized sensor readings, and health summary history when available.

Flutter only reads and displays trend data.

Flutter must not calculate trends as the source of truth.

Flutter must not read Firestore directly.

Trends are informational only.

They do not diagnose diseases, prescribe treatment, predict medical conditions, replace healthcare professionals, or provide emergency monitoring.

---

# Authentication

Every Trends endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access their own trend data.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Trend Categories

Supported trend categories:

| Category | Description |
|----------|-------------|
| BIOMARKER | Trends built from structured biomarkers inside processed medical reports. |
| SENSOR | Trends built from normalized sensor readings. |
| HEALTH_SCORE | Trends built from stored health score snapshots when available. |

---

# Trend Direction Values

Allowed values:

| Direction | Description |
|----------|-------------|
| INCREASING | Values generally go up over time. |
| DECREASING | Values generally go down over time. |
| STABLE | Values are mostly consistent. |
| FLUCTUATING | Values move up and down without a clear direction. |
| UNKNOWN | Not enough data to determine a direction. |

Trend direction is informational only.

It is not a diagnosis.

---

# Endpoint

## GET /api/v1/trends

### Purpose

Returns available health trends for the authenticated user.

This endpoint is used by the Trends screen.

It may return biomarker trends, sensor trends, health score trends, and short non-diagnostic trend insights.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

All query parameters are optional.

| Parameter | Required | Description |
|----------|----------|-------------|
| category | No | Optional trend category filter. Possible values: `BIOMARKER`, `SENSOR`, `HEALTH_SCORE`. |
| from | No | Optional start datetime or date for trend data. |
| to | No | Optional end datetime or date for trend data. |
| limit | No | Optional maximum number of trend points per trend. |

---

### Example Request

```text
GET /api/v1/trends
```

---

### Example Request With Filters

```text
GET /api/v1/trends?category=SENSOR&from=2026-07-01&to=2026-07-31&limit=30
```

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Trends retrieved successfully.",
  "data": {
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
  },
  "errors": null,
  "timestamp": "2026-07-04T12:40:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Trends/GetTrendsResponse.md
```

---

### Empty Data Response

If the user does not have enough data for trends, return empty lists and unknown health score trend.

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "No trend data is available yet.",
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

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid query parameter. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 422 | Validation failed. |
| 500 | Unexpected server error. |

---

# Standard Response Structure

All Trends endpoints follow the standard RepoCare API response format.

Successful Response:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-04T12:40:00Z"
}
```

Error Response:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "category",
      "message": "Invalid trend category."
    }
  ],
  "timestamp": "2026-07-04T12:40:00Z"
}
```

---

# Data Source Rules

Trends may use processed data from:

- Completed medical reports.
- Structured biomarkers.
- Normalized sensor readings.
- Health summary history when available.
- Report insights as supporting explanation context.
- Health alerts as optional explanation context.

For Medical Reports biomarkers, trends may use exact `EQ` values where appropriate. Bounded values with `LT`, `LTE`, `GT`, or `GTE` comparators must not be plotted as though the numeric threshold were exact. If trend arithmetic or charting cannot safely support bounded values, the backend must exclude those values from plotted trend points.

Trends must not use or expose:

- Raw extracted text.
- Raw Firestore document structures.
- Firebase Storage paths.
- Raw hardware packets.
- Gateway tokens.
- Device secrets.
- Firebase service account credentials.
- AI provider secrets.
- Unvalidated sensor readings.
- External API credentials.

---

# Backend Rules

The backend is responsible for:

- Validating Firebase ID Token.
- Identifying the authenticated user.
- Enforcing data ownership.
- Reading source data safely.
- Aggregating trend points.
- Calculating trend direction.
- Generating non-diagnostic trend insights.
- Filtering invalid or unsafe data.
- Returning DTOs to Flutter.

The backend must not expose Firestore document structures through this API.

---

# Flutter Rules

Flutter is responsible for:

- Calling the Trends API.
- Displaying charts.
- Displaying trend cards.
- Displaying empty states.
- Displaying loading states.
- Displaying errors.

Flutter must not:

- Read Firestore directly.
- Calculate trends as the source of truth.
- Access raw reports.
- Access Firebase Storage paths.
- Access raw sensor readings directly from Firestore.
- Generate medical conclusions locally.
- Call AI providers directly for trend explanations.

---

# Safety Rules

Trends are informational only.

Trends must not:

- Diagnose diseases.
- Prescribe medication.
- Recommend insulin dosing.
- Replace healthcare professionals.
- Make emergency decisions.
- Claim clinical-grade accuracy.
- Claim real-time medical monitoring.
- Predict medical conditions as facts.

When data is missing or insufficient, the backend must return empty trends or `UNKNOWN` direction instead of inventing values.

---

# Update Behavior

Trends are read-only from Flutter's perspective.

Trends may change when source data changes, such as:

- A new report is processed.
- Biomarker extraction is completed.
- Report insight is generated.
- A sensor reading is ingested.
- A device sync is completed.
- Health Summary is updated.
- Health Alert is generated or updated.

Flutter does not create, update, or delete trend data.

---

# Related DTO Specifications

```text
shared/dto-specs/Trends/GetTrendsResponse.md
shared/dto-specs/Trends/TrendResponse.md
shared/dto-specs/Trends/TrendPointResponse.md
shared/dto-specs/Trends/TrendInsightResponse.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/trends.md
shared/domain/medical-reports.md
shared/domain/sensor-readings.md
shared/domain/health-summary.md
shared/api-contracts/medical-reports.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/health-summary.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

```text
GET /api/v1/trends/biomarkers/{biomarkerCode}
GET /api/v1/trends/sensors/{readingType}
GET /api/v1/trends/health-score
```

These endpoints are not required in the current prototype.
