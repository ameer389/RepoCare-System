# Trends Domain Design

## Status

- `GET /api/v1/trends`: `IMPLEMENTED` on `main` for BIOMARKER v1 (deterministic backend aggregation, no AI, no Trends collection).
- `SENSOR` trends: `IMPLEMENTED`, computed on read from daily averages of `VALID` `heartRate`, `spo2`, and `bodyTemperature` readings (see Sensor trends below).
- `healthScoreTrend` returns `null` until Trends reads the Health Summary score history.

Trends v1 is a downstream, read-only, computed, non-diagnostic feature. It consumes backend-processed source data and does not require AI or its own Firestore collection.

## Ownership and boundaries

Trends owns:

- selecting eligible historical points;
- applying date and per-trend point limits;
- calculating a deterministic direction;
- producing one deterministic `TrendSummary` for every returned trend.

Trends does not own report processing, sensor ingestion or raw BLE cleanup, Health Score calculation, Health Alert generation or severity, AI-generated explanations, or separate Trend persistence.

Flutter calls the backend and owns presentation ordering. It must not read Firestore or Firebase Storage directly or calculate Trends as the source of truth.

## Categories and minimum points

Supported values are:

```text
BIOMARKER
SENSOR
HEALTH_SCORE
```

For every category:

- zero or one usable point: omit the trend;
- two usable points: return the trend with `direction = UNKNOWN`;
- three or more usable points: direction may be calculated.

## Direction

Allowed values are `INCREASING`, `DECREASING`, `STABLE`, `FLUCTUATING`, and `UNKNOWN`.

Direction must use multi-point behavior, not only the first and last values. A tolerance distinguishes meaningful movement from noise for direction only. Evidence-backed biomarker- or sensor-specific tolerances may be added during implementation; otherwise a conservative mathematical fallback may be used. Trends must not invent clinical thresholds, and direction tolerance must not replace Medical Reports `LOW` / `NORMAL` / `HIGH` classification.

## Biomarker trends

The source is usable structured data from `COMPLETED` Medical Reports.

- Return each supported canonical biomarker that has at least two usable points after filtering.
- Only `EQ` Medical Report values are usable as numeric plotted points in v1.
- `LT`, `LTE`, `GT`, and `GTE` values must not be flattened or plotted as exact values.
- Preserve the Medical Report flag; Trends does not reclassify it.
- The source date is the report's effective date, the same one Health Summary uses
  (`shared/domain/health-summary.md`, Effective date): `reportDate`, else the Asia/Riyadh calendar date of
  `uploadedAt`. `reportDate` is required on upload, so the fallback only covers older stored reports with a `null`
  `reportDate`; it keeps them in Trends instead of leaving them out while the dashboard still uses them.

When the same biomarker occurs more than once on the same source date:

- preserve the original source results in returned points;
- identical same-day values count as one date/value for direction calculation;
- differing same-day values make that date ambiguous for direction calculation only;
- do not average values or order them using `uploadedAt`;
- if fewer than three usable dates remain for direction, return `UNKNOWN`.

## Sensor trends

Trends consumes processed daily Sensor Reading points. Sensor Readings owns ingestion, validation, normalization, quality, and daily aggregation; Trends must not clean raw BLE samples.

- Current hardware-backed names include `heartRate`, `spo2`, and `bodyTemperature`.
- `stressLevel` remains optional/future hardware scope, and `glucose` remains an optional external source.
- Glucose remains simply `glucose`; do not infer fasting, post-meal, or random context.
- `INVALID` readings are not eligible evidence.
- Sensor-specific tolerances may be used when justified; otherwise use the conservative mathematical fallback.
- Transport does not change Trends architecture.

Daily points are computed on read by Sensor Readings; there is no stored daily collection. The aggregation is defined in `shared/domain/sensor-readings.md` (Storage and downstream processing): the mean of each Asia/Riyadh day's `VALID` readings, rounded to one decimal, in the normalized unit.

V1 sensor trends:

| Reading type | `trendId` | `name` | `unit` |
| --- | --- | --- | --- |
| `heartRate` | `sensor:heartRate` | Heart Rate | `bpm` |
| `spo2` | `sensor:spo2` | Blood Oxygen (SpO2) | `percent` |
| `bodyTemperature` | `sensor:bodyTemperature` | Wrist Temperature | `celsius` |

- `code` is the reading type. Each point has `sourceType = SENSOR_READING`, `sourceId = null`, `flag = null`, and `quality = VALID`.
- Without `from`, the source window is the 30 Asia/Riyadh days ending on `to` (or today). `from`, `to`, and `limit` then follow the processing order under Filtering.
- Direction uses the generic 5% mathematical fallback tolerance; no sensor-specific or clinical thresholds are defined.
- The summary is deterministic and non-clinical: title `<name> trend`, message `Daily average from your device readings over N days.` followed by one neutral sentence about the direction.

## Health Score trends

Trends consumes Health Score history; it does not calculate the score.

- Health Summary keeps a bounded history of approximately the latest 90 daily `{date, score, scoreVersion}` items in its existing model/document.
- One historical score point exists per Asia/Riyadh calendar day. Health Summary is computed on read, so history items are written only on days when the summary is computed; days without a computation have no point.
- Recalculation on the same day replaces that day's point; if the day's score becomes `null`, that day's point is removed. Unavailable scores are never stored as `0`.
- Only points with the same `scoreVersion` are usable together. Points from different score versions are never compared; Trends uses the current score version's points only.
- If fewer than two usable historical points exist, `healthScoreTrend` is `null`.
- Do not invent history from the current snapshot and do not backfill.

## Trend point

All v1 points use:

```text
value
unit
recordedDate: LocalDate
sourceType
sourceId
flag
quality
```

| Category | flag | quality |
| --- | --- | --- |
| BIOMARKER | May be populated | `null` |
| SENSOR | `null` | May be populated |
| HEALTH_SCORE | Normally `null` | Normally `null` |

The v1 point does not contain a UI `label` or an Instant `recordedAt`.

## Trend Summary

`TrendSummary` is separate from Report Insights. It is deterministic and non-AI in v1. Exactly one summary is nested in each returned `TrendResponse` and contains only `title` and `message`.

There is no summary ID, related trend ID, severity, or top-level summaries list. Severity and attention priority belong to Health Alerts.

## Trend IDs and ordering

`trendId` is a deterministic computed identifier, not a Firestore document ID and not evidence of Trend persistence.

Examples:

```text
biomarker:LDL
sensor:heartRate
health-score:overall
```

Backend ordering may be deterministic for API and test stability but must not imply medical priority. Flutter owns presentation ordering.

## Filtering

`GET /api/v1/trends` supports optional `category`, `from`, `to`, and `limit` filters.

- `from` and `to` are inclusive `LocalDate` values applied to the source date.
- Calendar-day interpretation uses `Asia/Riyadh` in v1.
- `from > to` is invalid.
- `limit` is a positive maximum number of points per returned trend.
- Apply date filters first, then select the latest N eligible returned points for each trend.
- Return selected points in ascending chronological order.
- Calculate direction from the remaining points and the same-day rules above.
- With a category filter, unrelated list sections remain `[]` and the unrelated singular section remains `null`.

## Empty state and persistence

A valid request with insufficient or no data returns `200 OK`. The envelope may carry an empty-state message, but the backend must not create fake trends or fake summaries. No global interpretation such as "your health is improving" belongs to Trends.

Trends remains computed/read-only in v1. Do not create a `trends` Firestore collection. Consume source services or repositories rather than raw ingestion details.

## Safety

Trends must not diagnose, prescribe, predict disease as fact, make emergency decisions, or claim clinical-grade monitoring. It must not expose raw Firestore documents, Firebase Storage paths, raw extracted text, raw hardware packets, credentials, raw provider responses, or unvalidated readings.

## Related contracts

```text
shared/api-contracts/trends.md
shared/dto-specs/Trends/GetTrendsResponse.md
shared/dto-specs/Trends/TrendResponse.md
shared/dto-specs/Trends/TrendPointResponse.md
shared/dto-specs/Trends/TrendSummaryResponse.md
shared/domain/medical-reports.md
shared/domain/sensor-readings.md
shared/domain/health-summary.md
```

## Decision log

| Date | Decision | Reason |
|------|----------|--------|
| 2026-11-26 | The biomarker source date is the Health Summary effective date (`reportDate`, else the Asia/Riyadh date of `uploadedAt`) instead of `reportDate` only. | Review finding TR-1 (`docs/FEATURE_REVIEW_2026-11.md`): a legacy `COMPLETED` report with `reportDate = null` could raise a dashboard attention item but never appeared in a trend. |
