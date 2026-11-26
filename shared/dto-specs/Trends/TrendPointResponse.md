# TrendPointResponse DTO

Represents one calendar-day point inside a returned Trend.

## Fields

| Field | Type | Nullable | Description |
| --- | --- | --- | --- |
| value | Number | No | Numeric point value. |
| unit | String | Yes | Normalized display unit. |
| recordedDate | LocalDate | No | Source calendar date in `YYYY-MM-DD`; v1 uses Asia/Riyadh day boundaries. For a biomarker point it is the report's effective date: `reportDate`, else the Asia/Riyadh date of `uploadedAt` (`shared/domain/trends.md`). |
| sourceType | String | No | `MEDICAL_REPORT`, `SENSOR_READING`, or `HEALTH_SUMMARY`. |
| sourceId | String | Yes | Source identifier when available. |
| flag | String | Yes | Preserved Medical Report flag for biomarker points. |
| quality | String | Yes | Backend-owned quality for sensor points. |

There is no UI `label` and no `recordedAt` timestamp in Trends v1.

## Source-specific rules

| Category | flag | quality |
| --- | --- | --- |
| BIOMARKER | `LOW`, `NORMAL`, `HIGH`, or `null` as preserved from Medical Reports | `null` |
| SENSOR | `null` | `VALID`, `SUSPECT`, or `UNKNOWN`; `INVALID` is not usable evidence |
| HEALTH_SCORE | Normally `null` | Normally `null` |

Only Medical Report values with `valueComparator = EQ` may become biomarker points. Bounded values must not be flattened into exact numeric points.

## Examples

Biomarker:

```json
{
  "value": 118,
  "unit": "mg/dL",
  "recordedDate": "2026-07-01",
  "sourceType": "MEDICAL_REPORT",
  "sourceId": "rep_002",
  "flag": "HIGH",
  "quality": null
}
```

Sensor:

```json
{
  "value": 78,
  "unit": "bpm",
  "recordedDate": "2026-07-04",
  "sourceType": "SENSOR_READING",
  "sourceId": "reading_daily_001",
  "flag": null,
  "quality": "VALID"
}
```

Health Score:

```json
{
  "value": 82,
  "unit": "score",
  "recordedDate": "2026-07-04",
  "sourceType": "HEALTH_SUMMARY",
  "sourceId": "2026-07-04",
  "flag": null,
  "quality": null
}
```

This DTO must not expose raw documents, storage paths, extracted text, raw hardware packets, or credentials.
