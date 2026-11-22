# GetHealthSummaryResponse DTO

## Purpose

Represents the dashboard-ready health summary returned for the authenticated user.

This DTO is used by Flutter to display the Home Dashboard summary without scanning multiple feature endpoints.

The response is computed by backend services on each read, using processed data from profile, medical reports, and health alerts in V1. `connectedDevices` and `lastSensorSync` come from the user's `devices` collection (devices with status `CONNECTED`, `SYNCED`, or `LOW_BATTERY`). Sensor-derived summaries and meal analyses are target sources that stay empty/null until their features own validated processed data. Report Insights is not a Health Summary source.

This DTO is informational only and must not be treated as a medical diagnosis.

---

# Returned By

```text
GET /api/v1/health-summary
```

---

# Fields

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| healthScore | Integer | Yes | Heart Health Score (user-facing name): estimated informational cardiometabolic score (0–100) based on 3 of the 4 Life's Essential 8 health factors (BMI, non-HDL cholesterol, blood glucose). `null` when age is missing or under 20, or any component is unavailable. Non-null if and only if all 3 `scoreBasis` items are `USED`. Independent from `overallStatus`. |
| scoreBasis | List<ScoreBasisItem> | No | Always exactly 3 items in the fixed order `BMI`, `LIPIDS`, `GLUCOSE`. Shows which components were used and why others are unavailable. |
| overallStatus | String | No | General non-diagnostic status: `GOOD`, `ATTENTION`, or `INCOMPLETE`. |
| attentionItems | List<AttentionItem> | No | Attention evidence behind `ATTENTION`. Non-empty if and only if `overallStatus = ATTENTION`; empty list otherwise. |
| latestSummary | String | No | Short deterministic backend summary text. Names unavailable score components and attention panels; contains no biomarker values. |
| latestReportId | String | Yes | Latest `COMPLETED` medical report identifier. Not limited to the 24-month evidence window. |
| latestReportDate | LocalDate | Yes | Date of the latest `COMPLETED` medical report. |
| latestBiomarkers | List<BiomarkerHighlight> | No | Up to 5 highlights from the latest `COMPLETED` report only (`LOW`/`HIGH` first). Empty list when none. |
| activeAlerts | List<HealthAlertSummary> | No | Dashboard copy of real persisted active alerts. Empty list is normal. |
| connectedDevices | List<ConnectedDeviceSummary> | No | Connected or recently synced devices. |
| lastSensorSync | Instant | Yes | Timestamp of the latest sensor synchronization. |
| lastUpdated | Instant | Yes | Timestamp when the persisted summary snapshot was last successfully generated. `null` when no snapshot exists. |

Only `COMPLETED` reports whose effective date (`reportDate`, else the Asia/Riyadh date of `uploadedAt`) is within the last 24 months count as evidence for `healthScore`, `scoreBasis`, `overallStatus`, and `attentionItems`. See `shared/domain/health-summary.md`.

---

# ScoreBasisItem Fields

Represents one Heart Health Score component. No biomarker values are included.

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| component | String | No | `BMI`, `LIPIDS`, or `GLUCOSE`. |
| status | String | No | `USED` or `UNAVAILABLE`. |
| points | Integer | Yes | Component points 0–100 when `USED`; `null` when `UNAVAILABLE`. |
| reason | String | Yes | `null` when `USED`; otherwise one of the reason values below. |
| sourceType | String | Yes | `PROFILE` or `MEDICAL_REPORT` when evidence was identified; `null` when no evidence was identified. |
| sourceReportId | String | Yes | Source report identifier; set only when `sourceType = MEDICAL_REPORT`. |
| reportDate | LocalDate | Yes | Effective date of the source report; set only when `sourceType = MEDICAL_REPORT`. |

## Status Values

- USED
- UNAVAILABLE

## Reason Values

| Reason | Meaning |
|--------|---------|
| AGE_NOT_ELIGIBLE | Age is under 20 (all 3 items). |
| MISSING_PROFILE_DATA | Age is missing or invalid (all 3 items), or height/weight is missing or invalid (BMI). |
| BMI_NOT_SCORED | BMI is below the range the score uses (`sourceType = PROFILE`). |
| NO_RECENT_RESULT | No usable result for this component in the last 24 months. |
| RESULT_NOT_SCORABLE | The newest result for this component cannot be used for the score (`sourceType = MEDICAL_REPORT`, with the report). |

Reason codes are neutral and non-diagnostic.

## Source Type Values

- PROFILE
- MEDICAL_REPORT

---

# AttentionItem Fields

Represents one group of attention evidence. No biomarker values or names are included in V1.

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| type | String | No | `MEDICAL_REPORT` or `PROFILE_BMI`. |
| panel | String | Yes | Biomarker `panelType` (`CBC`, `LFT`, `KFT`, `LIPID_PROFILE`, `BLOOD_GLUCOSE`) for `MEDICAL_REPORT`; `null` for `PROFILE_BMI`, or when an older stored biomarker has no `panelType`. |
| count | Integer | No | Number of attention biomarkers in the group; `1` for `PROFILE_BMI`. |
| sourceReportId | String | Yes | Source report for `MEDICAL_REPORT`; `null` for `PROFILE_BMI`. |
| reportDate | LocalDate | Yes | Effective date of the source report for `MEDICAL_REPORT`; `null` for `PROFILE_BMI`. |

`MEDICAL_REPORT` items are grouped by `(panel, sourceReportId)`. Order: `PROFILE_BMI` first, then `reportDate` descending, then `panel`.

## Type Values

- MEDICAL_REPORT
- PROFILE_BMI

---

# Overall Status Values

Possible values:

- GOOD
- ATTENTION
- INCOMPLETE

## Meaning

| Status | Meaning |
|--------|---------|
| GOOD | Recent processed health evidence does not currently show an informational concern requiring attention. It does not mean the user is medically healthy in every way. |
| ATTENTION | Recent processed health evidence contains at least one item that may need attention. `attentionItems` lists it. |
| INCOMPLETE | No attention evidence exists, and no biomarker's newest measured result (completed reports from the last 24 months) has a flag. Profile data alone never yields `GOOD`. |

Priority: `ATTENTION > INCOMPLETE > GOOD`.

`overallStatus` is not derived from `healthScore`. Valid combinations include `healthScore = 90` with `ATTENTION`, and `healthScore = null` with `GOOD` or `ATTENTION`. A `null` score does not mean the summary is `INCOMPLETE`.

---

# BiomarkerHighlight Fields

Represents an important biomarker shown in the dashboard summary.

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| code | String | No | Standard biomarker code. |
| displayName | String | No | User-facing biomarker name. |
| value | Decimal | Yes | Biomarker value. |
| valueComparator | String | Yes | Comparator for the biomarker value: EQ, LT, LTE, GT, or GTE. Null when `value` is null. |
| unit | String | Yes | Measurement unit. |
| flag | String | Yes | Informational biomarker flag. |
| sourceReportId | String | No | Medical report that produced this biomarker. |
| reportDate | LocalDate | Yes | Date of the source report. |

## Biomarker Flag Values

Possible values:

- LOW
- NORMAL
- HIGH

The flag is informational only.

It is not a diagnosis.

If a highlight exposes a bounded Medical Reports biomarker value, it must preserve `valueComparator` instead of silently flattening the result. Exact values use `EQ`; bounded values use `LT`, `LTE`, `GT`, or `GTE`; when `value` is null, `valueComparator` is null.

---

# HealthAlertSummary Fields

Represents an informational alert shown on the dashboard.

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| alertId | String | No | Alert identifier. |
| title | String | No | Short alert title. |
| message | String | No | User-facing alert message. |
| severity | String | No | App-level attention severity. |
| sourceType | String | No | Source that generated the alert. |
| sourceId | String | Yes | Related source identifier. |

## Severity Values

Possible values:

- LOW
- MEDIUM
- HIGH

Severity is application-level attention priority.

It is not clinical emergency severity.

## Source Type Values

Possible values:

- SYSTEM
- PROFILE
- MEDICAL_REPORT
- SENSOR_READING
- DEVICE
- MEAL_ANALYSIS


---

# ConnectedDeviceSummary Fields

Represents a connected or recently synced device.

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| deviceId | String | No | Device identifier. |
| deviceName | String | No | User-facing device name. |
| lastSyncAt | Instant | Yes | Latest successful sync timestamp. |
| status | String | No | Device sync status. |

## Device Status Values

Possible values:

- CONNECTED
- SYNCED
- DISCONNECTED
- LOW_BATTERY
- UNKNOWN

---

# Example - Summary With Score

Score `round((100 + 100 + 60) / 3) = 87`. Status is `ATTENTION` because of the `HIGH` fasting glucose flag; `attentionItems` has the matching group. All other in-window biomarkers are `NORMAL`.

```json
{
  "healthScore": 87,
  "scoreBasis": [
    {
      "component": "BMI",
      "status": "USED",
      "points": 100,
      "reason": null,
      "sourceType": "PROFILE",
      "sourceReportId": null,
      "reportDate": null
    },
    {
      "component": "LIPIDS",
      "status": "USED",
      "points": 100,
      "reason": null,
      "sourceType": "MEDICAL_REPORT",
      "sourceReportId": "rep_120001",
      "reportDate": "2026-05-15"
    },
    {
      "component": "GLUCOSE",
      "status": "USED",
      "points": 60,
      "reason": null,
      "sourceType": "MEDICAL_REPORT",
      "sourceReportId": "rep_123456",
      "reportDate": "2026-06-20"
    }
  ],
  "overallStatus": "ATTENTION",
  "attentionItems": [
    {
      "type": "MEDICAL_REPORT",
      "panel": "BLOOD_GLUCOSE",
      "count": 1,
      "sourceReportId": "rep_123456",
      "reportDate": "2026-06-20"
    }
  ],
  "latestSummary": "Your estimated Heart Health Score is 87/100. 1 result in your blood glucose tests may need attention.",
  "latestReportId": "rep_123456",
  "latestReportDate": "2026-06-20",
  "latestBiomarkers": [
    {
      "code": "GLUCOSE_FASTING",
      "displayName": "Fasting Blood Glucose",
      "value": 104.0,
      "valueComparator": "EQ",
      "unit": "mg/dL",
      "flag": "HIGH",
      "sourceReportId": "rep_123456",
      "reportDate": "2026-06-20"
    },
    {
      "code": "EGFR",
      "displayName": "Estimated Glomerular Filtration Rate",
      "value": 60.0,
      "valueComparator": "GT",
      "unit": "mL/min/1.73m²",
      "flag": "NORMAL",
      "sourceReportId": "rep_123456",
      "reportDate": "2026-06-20"
    }
  ],
  "activeAlerts": [
    {
      "alertId": "alert_001",
      "title": "Glucose needs attention",
      "message": "Your glucose value is above the reference range in your latest report.",
      "severity": "MEDIUM",
      "sourceType": "MEDICAL_REPORT",
      "sourceId": "rep_123456"
    }
  ],
  "connectedDevices": [],
  "lastSensorSync": null,
  "lastUpdated": "2026-07-03T17:30:00Z"
}
```

---

# Example - Incomplete Summary

Empty state: no profile data and no `COMPLETED` reports. `lastUpdated` is `null` when no snapshot exists.

```json
{
  "healthScore": null,
  "scoreBasis": [
    {
      "component": "BMI",
      "status": "UNAVAILABLE",
      "points": null,
      "reason": "MISSING_PROFILE_DATA",
      "sourceType": null,
      "sourceReportId": null,
      "reportDate": null
    },
    {
      "component": "LIPIDS",
      "status": "UNAVAILABLE",
      "points": null,
      "reason": "MISSING_PROFILE_DATA",
      "sourceType": null,
      "sourceReportId": null,
      "reportDate": null
    },
    {
      "component": "GLUCOSE",
      "status": "UNAVAILABLE",
      "points": null,
      "reason": "MISSING_PROFILE_DATA",
      "sourceType": null,
      "sourceReportId": null,
      "reportDate": null
    }
  ],
  "overallStatus": "INCOMPLETE",
  "attentionItems": [],
  "latestSummary": "Not enough recent health data is available yet to generate a complete health summary. Add your age, height, and weight to your profile to calculate your Heart Health Score.",
  "latestReportId": null,
  "latestReportDate": null,
  "latestBiomarkers": [],
  "activeAlerts": [],
  "connectedDevices": [],
  "lastSensorSync": null,
  "lastUpdated": null
}
```

No synthetic alert is returned in the empty state.

---

# Example - Status Without Score

A recent CBC with all measured biomarkers `NORMAL` makes the status `GOOD`; no lipid or glucose result exists in the last 24 months, so the score is `null`.

```json
{
  "healthScore": null,
  "scoreBasis": [
    {
      "component": "BMI",
      "status": "USED",
      "points": 100,
      "reason": null,
      "sourceType": "PROFILE",
      "sourceReportId": null,
      "reportDate": null
    },
    {
      "component": "LIPIDS",
      "status": "UNAVAILABLE",
      "points": null,
      "reason": "NO_RECENT_RESULT",
      "sourceType": null,
      "sourceReportId": null,
      "reportDate": null
    },
    {
      "component": "GLUCOSE",
      "status": "UNAVAILABLE",
      "points": null,
      "reason": "NO_RECENT_RESULT",
      "sourceType": null,
      "sourceReportId": null,
      "reportDate": null
    }
  ],
  "overallStatus": "GOOD",
  "attentionItems": [],
  "latestSummary": "Your recent results are within their provided reference ranges. Add a recent lipid profile and a recent HbA1c or fasting glucose result to calculate your Heart Health Score.",
  "latestReportId": "rep_200001",
  "latestReportDate": "2026-09-10",
  "latestBiomarkers": [
    {
      "code": "HGB",
      "displayName": "Hemoglobin",
      "value": 14.2,
      "valueComparator": "EQ",
      "unit": "g/dL",
      "flag": "NORMAL",
      "sourceReportId": "rep_200001",
      "reportDate": "2026-09-10"
    }
  ],
  "activeAlerts": [],
  "connectedDevices": [],
  "lastSensorSync": null,
  "lastUpdated": "2026-09-10T09:15:00Z"
}
```

---

# Wrapped API Response Example

Score `round((70 + 100 + 100) / 3) = 90`: BMI 27 gives 70 points but is not attention evidence (only < 18.5 or >= 30 is), and all in-window biomarkers are `NORMAL`, so the status is `GOOD`.

```json
{
  "success": true,
  "message": "Health summary retrieved successfully.",
  "data": {
    "healthScore": 90,
    "scoreBasis": [
      {
        "component": "BMI",
        "status": "USED",
        "points": 70,
        "reason": null,
        "sourceType": "PROFILE",
        "sourceReportId": null,
        "reportDate": null
      },
      {
        "component": "LIPIDS",
        "status": "USED",
        "points": 100,
        "reason": null,
        "sourceType": "MEDICAL_REPORT",
        "sourceReportId": "rep_120001",
        "reportDate": "2026-05-15"
      },
      {
        "component": "GLUCOSE",
        "status": "USED",
        "points": 100,
        "reason": null,
        "sourceType": "MEDICAL_REPORT",
        "sourceReportId": "rep_123456",
        "reportDate": "2026-06-20"
      }
    ],
    "overallStatus": "GOOD",
    "attentionItems": [],
    "latestSummary": "Your estimated Heart Health Score is 90/100. Your recent results are within their provided reference ranges.",
    "latestReportId": "rep_123456",
    "latestReportDate": "2026-06-20",
    "latestBiomarkers": [
      {
        "code": "HBA1C",
        "displayName": "HbA1c",
        "value": 5.4,
        "valueComparator": "EQ",
        "unit": "%",
        "flag": "NORMAL",
        "sourceReportId": "rep_123456",
        "reportDate": "2026-06-20"
      }
    ],
    "activeAlerts": [],
    "connectedDevices": [],
    "lastSensorSync": null,
    "lastUpdated": "2026-07-03T17:30:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Notes

- Flutter must not calculate `healthScore`.
- Flutter must not calculate `overallStatus`, `scoreBasis`, or `attentionItems`.
- Flutter shows `healthScore` to users as "Heart Health Score".
- Flutter must display score availability and `overallStatus` separately; `healthScore == null` must not be treated as `INCOMPLETE`.
- Flutter must keep `lastUpdated` nullable.
- Flutter must not generate alerts.
- Flutter must not scan reports or sensor readings to build this DTO.
- Backend computes this DTO from processed data on each read.
- This DTO must not expose Firestore document structures.
- This DTO must not expose Firebase Storage paths.
- This DTO must not expose raw extracted text.
- This DTO must not expose internal processing metadata, `scoreVersion`, or score history.
- Health Summary is read-only from Flutter's perspective.
- All values are informational and non-diagnostic.
