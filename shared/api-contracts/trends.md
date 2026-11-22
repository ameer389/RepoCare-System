# Trends API Contract

## Status

- `GET /api/v1/trends`: `IMPLEMENTED` on `main` for BIOMARKER v1 (deterministic backend aggregation, no AI, no Trends collection).
- `SENSOR` trends: `IMPLEMENTED`, computed on read from daily averages of `VALID` `heartRate`, `spo2`, and `bodyTemperature` readings (see `shared/domain/trends.md`, Sensor trends).
- `healthScoreTrend` returns `null` until Trends reads the Health Summary score history.

## Overview

Trends is a downstream, computed, read-only API over processed Medical Reports, processed daily Sensor Readings, and Health Score history. It is informational and non-diagnostic. Trends v1 has no AI dependency and no Trends Firestore collection.

## Endpoint

```text
GET /api/v1/trends
```

Authentication is required with `Authorization: Bearer <Firebase ID Token>`. The backend verifies the token and returns only the authenticated user's data.

## Query parameters

| Parameter | Required | Type | Rules |
| --- | --- | --- | --- |
| category | No | String | `BIOMARKER`, `SENSOR`, or `HEALTH_SCORE` |
| from | No | LocalDate | Inclusive source date in `YYYY-MM-DD` |
| to | No | LocalDate | Inclusive source date in `YYYY-MM-DD` |
| limit | No | Integer | Positive maximum points **per trend** |

V1 calendar dates use `Asia/Riyadh`. `from > to`, invalid dates/categories, and non-positive limits are 400-level validation errors.

Processing order:

1. Select the requested category or all categories.
2. Apply inclusive date filters to each source date.
3. Select the latest `limit` eligible points for each trend when present.
4. Return selected points in ascending chronological order.
5. Calculate direction from those points, including biomarker same-day ambiguity rules.

With a category filter, response shape remains stable: unrelated list sections are `[]`, and an unrelated `healthScoreTrend` is `null`.

## Success response

Status: `200 OK`

```json
{
  "success": true,
  "message": "Trends retrieved successfully.",
  "data": {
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
  },
  "errors": null,
  "timestamp": "2026-09-19T09:00:00Z"
}
```

Two points always produce `UNKNOWN`. A returned trend always contains exactly one nested deterministic `summary`.

## Empty response

Insufficient or absent data is a successful empty state:

```json
{
  "success": true,
  "message": "No trend data is available yet.",
  "data": {
    "biomarkerTrends": [],
    "sensorTrends": [],
    "healthScoreTrend": null,
    "generatedAt": "2026-09-19T09:00:00Z"
  },
  "errors": null,
  "timestamp": "2026-09-19T09:00:00Z"
}
```

Do not create a fake `TrendSummary` for an empty response.

## Eligibility rules

- Zero or one usable point: omit the trend.
- Two usable points: return it with `UNKNOWN` direction.
- Three or more usable points: direction may be calculated from multi-point movement.
- Medical values are eligible only when `valueComparator = EQ`; never flatten bounded values.
- Preserve Medical Report flags; Trends does not reclassify them.
- `INVALID` sensor readings are not eligible evidence.
- Health Score history is one point per Asia/Riyadh day, with same-day recalculation replacing that point.
- Health Score points are usable together only when they share the same `scoreVersion`; points from different score versions are never compared.
- Fewer than two usable Health Score history points means `healthScoreTrend = null`.

Detailed same-day biomarker and direction rules are defined in `shared/domain/trends.md`.

## Errors

| Status | Description |
| --- | --- |
| 400 | Invalid query parameter, date range, or limit. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 500 | Unexpected server error. |

## Boundaries

- Flutter must not read Firestore, calculate Trends as the source of truth, or call AI for Trend summaries.
- Backend owns filtering, eligibility, direction, and deterministic summary generation.
- Trends consumes processed source data and must not clean raw BLE samples or recalculate Medical Report flags or Health Score.
- Do not expose raw documents, storage paths, extracted text, provider responses, hardware packets, or credentials.

## Related DTOs

```text
shared/dto-specs/Trends/GetTrendsResponse.md
shared/dto-specs/Trends/TrendResponse.md
shared/dto-specs/Trends/TrendPointResponse.md
shared/dto-specs/Trends/TrendSummaryResponse.md
```

Potential specialized endpoints are future scope and are not part of v1.
