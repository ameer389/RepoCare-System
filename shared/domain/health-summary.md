# Health Summary Domain Design

---

# Document Information

## Purpose

This document defines the domain design of the Health Summary feature in RepoCare.

It describes what the health summary represents, what data sources it uses, how the Heart Health Score and Overall Status are derived, when the summary is computed, what business rules apply, and how it relates to the dashboard, Trends, and AI retrieval.

This document does not define API endpoints, DTO shapes, Flutter UI implementation, or backend code.

---

## Scope

This document covers:

- Health summary purpose
- Source data
- Summary components
- Evidence window
- Latest report and biomarker highlight selection
- Heart Health Score V1 methodology and score basis
- Overall Status rules and attention items
- Latest summary wording
- Health Score history
- Compute-on-read strategy and failure isolation
- Empty state
- Relationship with dashboard, Trends, and AI RAG context
- Feature boundaries
- Known limitations and the 2026-10-10 decision log

---

## Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/api-contracts/health-summary.md
shared/dto-specs/health-summary/
shared/domain/medical-reports.md
shared/domain/trends.md
```

---

# Overview

Health Summary is the feature responsible for providing a fast, aggregated view of the user's current health information.

Instead of making Flutter scan all reports, sensor readings, health alerts, devices, and meal analyses, the backend computes one dashboard-ready summary when it is requested and persists it in the `healthSummary` collection.

The Health Summary is generated and updated only by backend services.

Flutter reads the summary through backend APIs and displays it in the dashboard.

Health Summary is informational only.

It does not diagnose diseases, prescribe treatment, replace healthcare professionals, or provide emergency medical decisions.

Health Summary is backend-owned, read-only from Flutter, based only on processed and validated source facts, and independent from AI for the Heart Health Score, Overall Status, and summary wording.

---

# Feature Boundaries

## Health Summary Owns

The Health Summary feature owns:

- Dashboard health summary data
- Overall informational health status and its attention items
- Heart Health Score value, its calculation, and its score basis
- Latest report summary
- Latest important biomarker highlights
- Dashboard copy of active alerts
- Connected device summary
- Last sensor sync information
- Health Score daily history
- Summary computation rules
- AI context preparation support

---

## Health Summary Does Not Own

The Health Summary feature does not own:

- Medical report upload
- OCR processing
- Biomarker extraction
- Biomarker flags
- Health Alert generation, severity, or status lifecycle
- Meal image analysis
- Sensor device pairing
- Raw sensor ingestion, validation, or quality
- AI chat response generation
- Medical diagnosis
- Emergency detection

Other features produce source data.

Health Summary reads processed source data when the summary is requested and stores a dashboard-ready snapshot.

---

# Source Data

Health Summary may use processed data from the following sources.

| Source | Usage |
|--------|-------|
| `healthProfiles` | Age, height, weight, chronic conditions (score eligibility, BMI, glucose rules, context). |
| `medicalReports` | `COMPLETED` reports, structured biomarkers, panel types, flags, comparators, report dates. |
| `healthAlerts` | Active informational alerts (dashboard copy only). |
| `sensorReadings` | Processed readings and sync information, once the Sensor feature owns validated processed data. |
| `devices` | `connectedDevices` and `lastSensorSync` (see Connected Devices Summary). Dashboard device fields only. |
| `mealAnalyses` | Nutrition summaries, only if/when Meal Analysis becomes an approved Health Summary source. |

## V1 practical sources

The first implementation relies on:

- Profile
- Medical Reports
- Health Alerts
- Devices (only for `connectedDevices` and `lastSensorSync`)

`connectedDevices` and `lastSensorSync` come from the `devices` collection. Sensor-derived summaries and Meal fields stay in the contract and projection, but remain empty/null until their source feature owns validated processed data.

The Heart Health Score and Overall Status do not use the same inputs. See the sections below.

## Source data rules

Health Summary must use processed and validated data only.

The `healthAlerts` collection is the alert source of truth. `healthSummary.activeAlerts` is only a lightweight dashboard copy, read from `healthAlerts` each time the summary is computed.

Health Summary must not use raw Firestore documents directly as AI input.

It must not expose raw extracted text, Firebase Storage paths, or internal processing metadata.

---

# Health Summary Components

A health summary contains the following components:

| Component | Description |
|----------|-------------|
| healthScore | Heart Health Score: estimated informational score (0–100) from the supported V1 factors, or `null`. |
| scoreBasis | Exactly 3 items (BMI, LIPIDS, GLUCOSE) showing whether each score component was used, its points, or why it is unavailable. |
| overallStatus | General non-diagnostic status label: `GOOD`, `ATTENTION`, or `INCOMPLETE`. |
| attentionItems | Groups of attention evidence behind `ATTENTION`; empty list otherwise. |
| latestSummary | Short deterministic backend summary text. |
| latestReportId | Latest `COMPLETED` medical report identifier. |
| latestReportDate | Date of the latest `COMPLETED` medical report. |
| latestBiomarkers | Up to 5 biomarker highlights from the latest `COMPLETED` report. |
| activeAlerts | Dashboard copy of current informational alerts. |
| connectedDevices | Connected or recently synced devices. |
| lastSensorSync | Timestamp of latest sensor synchronization. |
| lastUpdated | Timestamp when the persisted summary snapshot was last successfully generated; `null` when no snapshot exists. |

Internal (not part of the public response):

| Component | Description |
|----------|-------------|
| scoreHistory | Bounded daily Health Score history used by Trends. |
| scoreVersion | Score methodology version stored with history items. |

---

# Report Dates and Ordering

## Effective date

Every `COMPLETED` report has one effective date:

```text
effectiveDate = reportDate, else the Asia/Riyadh calendar date of uploadedAt
```

`reportDate` is required on upload and the upload validation rejects future dates, so a stored `reportDate` is never later than the upload day. Health Summary adds no rule for future report dates. Older stored documents may have a `null` `reportDate`; the `uploadedAt` fallback covers them.

## Ordering

Wherever Health Summary selects among Medical Reports, it uses only `COMPLETED` reports and this deterministic ordering:

```text
effectiveDate DESC
processedAt DESC
uploadedAt DESC
reportId (lexical, deterministic tie-break)
```

Upload order alone must not be used.

---

# Evidence Window

Only `COMPLETED` reports whose effective date is within the last 24 months are evidence for the Heart Health Score, the Overall Status, and `attentionItems`:

```text
effectiveDate >= (today in Asia/Riyadh) minus 24 months   (inclusive)
```

Reports outside the window stay visible in Medical Reports and are not deleted or changed.

The latest report display is not windowed. `latestReportId`, `latestReportDate`, and `latestBiomarkers` always come from the single latest `COMPLETED` report, even when that report is older than 24 months. In that case the latest report is still shown, but it does not count as score, status, or attention evidence.

Rationale: ADA recommends retesting at least every 3 years after normal diabetes screening results, and the 2018 AHA/ACC cholesterol guideline recommends reassessing lipids every 4–6 years in adults. A 24-month window is stricter than both, so a result that is too old to describe the user's current state is not used.

---

# Latest Report

`latestReportId`, `latestReportDate`, and `latestBiomarkers` are based on the single latest `COMPLETED` medical report selected with the ordering above. This selection is not limited by the evidence window.

If no `COMPLETED` report exists:

```text
latestReportId = null
latestReportDate = null
latestBiomarkers = []
```

---

# Biomarker Highlights

`latestBiomarkers` contains biomarkers from the one selected latest `COMPLETED` report only.

Biomarkers from multiple reports must not be mixed in this field.

Maximum:

```text
5 biomarkers
```

Selection preference:

1. Measured values with flag `LOW` or `HIGH`.
2. Remaining measured values.
3. Preserve original report order as much as possible within each group. Report order is panel order (`CBC`, `LFT`, `KFT`, `LIPID_PROFILE`, `BLOOD_GLUCOSE`), then the biomarker `order` inside its panel.

A measured biomarker may still be included when its flag is `null`.

Each biomarker highlight includes:

- code
- displayName
- value
- valueComparator
- unit
- flag
- sourceReportId
- reportDate

Full biomarker details remain inside the Medical Reports feature.

Bounded values must be preserved. Exact values use `EQ`; bounded values use `LT`, `LTE`, `GT`, or `GTE`; when `value` is null, `valueComparator` is null.

Critical invariant:

```text
">60"  ->  value = 60, valueComparator = GT
```

It must never silently become an exact `60`.

---

# Heart Health Score

## Direction

The user-facing name of `healthScore` is **Heart Health Score**. The API field name stays `healthScore`.

The Heart Health Score is an estimated, informational cardiometabolic score based on 3 of the 4 Life's Essential 8 health factors: BMI, non-HDL cholesterol, and blood glucose. Blood pressure is excluded because RepoCare has no blood-pressure source.

It is not a percentage of normal biomarkers and it does not try to combine every available source into one number. No trustworthy single formula combines Profile, CBC, LFT, KFT, Lipids, Glucose, and Sensors into one general health score.

Therefore:

```text
Heart Health Score = evidence-backed numeric subset only
Overall Status     = broader multi-source health context
```

The Heart Health Score must be described as an estimated/informational score based on the currently available supported factors.

It must not be presented as:

- a diagnosis
- complete overall clinical health
- an official Life's Essential 8 score
- mortality risk
- a validated whole-person health index

The component score tables follow published Life's Essential 8 scoring. Deliberate deviation: Life's Essential 8 subtracts 20 points from the lipid score for people on lipid-lowering treatment. RepoCare does not apply this decrement, because Profile medications are free text and cannot be classified reliably (see Medications).

## Score version

```text
REPOCARE_HS_V1
```

## Score Range

```text
0 to 100 (integer), or null
```

## Components

V1 uses three components:

```text
BMI
Blood Lipids (non-HDL cholesterol)
Blood Glucose
```

All three components must be available. If any component is unavailable:

```text
healthScore = null
```

If all three are available:

```text
healthScore = round((BMI_SCORE + LIPID_SCORE + GLUCOSE_SCORE) / 3)
```

`0` must never be used as a substitute for an unavailable component or score.

## Age eligibility

The V1 adult scoring direction applies only when:

```text
age >= 20
```

For users younger than 20, or with no valid age, all three components are unavailable and:

```text
healthScore = null
```

No pediatric formula is defined in V1. The Profile backend accepts any positive age, so Health Summary itself enforces score eligibility.

## BMI component

```text
BMI = weightKg / (heightMeters ^ 2)
```

Requires `age >= 20`, a valid `heightCm`, and a valid `weightKg` from the current Profile.

| BMI | Score |
|-----|-------|
| 18.5 <= BMI < 25 | 100 |
| 25.0 <= BMI < 30 | 70 |
| 30.0 <= BMI < 35 | 30 |
| 35.0 <= BMI < 40 | 15 |
| BMI >= 40 | 0 |
| BMI < 18.5 | Component unavailable |

An underweight user must not receive `100`, and V1 does not invent an underweight penalty.

## Lipid component

The lipid component uses non-HDL cholesterol (mg/dL).

| non-HDL (mg/dL) | Score |
|-----------------|-------|
| < 130 | 100 |
| 130 – 159 | 60 |
| 160 – 189 | 40 |
| 190 – 219 | 20 |
| >= 220 | 0 |

Allowed evidence:

- **Direct:** `NON_HDL_C`.
- **Derived (Heart Health Score only):** `TOTAL_CHOLESTEROL - HDL_C`.

Derived non-HDL is computable only when:

- both values come from the same Medical Report;
- both values are present and finite;
- both comparators are `EQ`;
- both units are compatible and supported (canonical mg/dL).

Rules:

- Do not derive across two different reports.
- Do not persist the derived value as a Medical Reports biomarker. The Medical Reports rule "no derived biomarkers" is unchanged; the derived value is only a score calculation input.
- Within one report, direct `NON_HDL_C` takes precedence over derived evidence. If the report has a measured direct `NON_HDL_C` that cannot be scored (for example an ambiguous bounded value), the component is unavailable; the derived value from the same report must not be used instead.
- Between reports, the evidence selection rules below apply.

Example:

```text
2026-09-20 -> TOTAL_CHOLESTEROL + HDL_C  (derivable non-HDL)
2026-08-01 -> direct NON_HDL_C
Result: use the 2026-09-20 evidence.
```

## Glucose component

RepoCare must not diagnose diabetes from a lab result.

### Known diabetes

Known diabetes in V1 comes only from Profile `chronicConditions`. An entry, trimmed and compared case-insensitively, indicates known diabetes when it:

- contains `diabet`, `سكري`, or `السكر`; and
- does not contain `prediabet`, `pre-diabet`, `insipidus`, `مقدمات السكري`, or `ما قبل السكري`.

Known diabetes must not be inferred from medication names, HbA1c alone, or fasting glucose alone.

### User without known diabetes

Allowed inputs: `HBA1C` (%) and `GLUCOSE_FASTING` (mg/dL).

Not used: `GLUCOSE_RANDOM`, `GLUCOSE_UNSPECIFIED`, `GLUCOSE_POSTPRANDIAL_2H`.

| Evidence | Score |
|----------|-------|
| HbA1c < 5.7 | 100 |
| HbA1c 5.7 – 6.4 | 60 |
| Fasting glucose < 100 | 100 |
| Fasting glucose 100 – 125 | 60 |

If the selected evidence is at or beyond a diagnostic-range boundary (`HbA1c >= 6.5` or fasting glucose `>= 126`):

```text
Glucose component = unavailable
```

Do not assign `0` and do not diagnose diabetes. Medical Reports and Health Alerts continue to represent the abnormal source truth independently, and Overall Status still reflects the Medical Report flag.

When HbA1c and fasting glucose candidates have the same effective date, prefer:

```text
HBA1C > GLUCOSE_FASTING
```

This is a deterministic RepoCare implementation rule, not a claim that HbA1c is universally superior.

### User with known diabetes

Uses `HBA1C` only. Fasting glucose is not a candidate for these users.

| HbA1c (%) | Score |
|-----------|-------|
| < 7.0 | 40 |
| 7.0 – 7.9 | 30 |
| 8.0 – 8.9 | 20 |
| 9.0 – 9.9 | 10 |
| >= 10 | 0 |

If no HbA1c exists in the evidence window, the component is unavailable. A newer fasting-glucose-only report never blocks an older HbA1c inside the window.

No other diabetic scoring table is defined.

## Evidence selection

Core rule:

> For each score component, the newest **measured** evidence inside the evidence window decides.

- Components are selected independently and do not need to come from the same report or date.
- BMI comes from the current Profile; Lipids and Glucose come from `COMPLETED` Medical Reports inside the evidence window.
- Medical Report candidates are evaluated newest to oldest using the report ordering above.

Skip to an older candidate **only** when the newer candidate has no usable value:

- the value is `null` (including schema-completed biomarkers that were not in the report);
- the unit is unsupported or incompatible;
- the value has no comparator (a missing comparator is never treated as `EQ`);
- derived non-HDL is not computable (parts in different reports, a non-`EQ` comparator, or a missing part).

If the newest measured evidence exists but cannot be scored, **stop**: the component is unavailable. Never fall back to older evidence in that case. Cases that stop:

- a diagnostic-range glucose result for a user without known diabetes;
- an ambiguous bounded value (see Bounded values);
- BMI < 18.5 (BMI has only the current Profile as its source).

Worked example (user without known diabetes):

```text
2026-09 report -> HbA1c 7.2 %
2025-03 report -> HbA1c 5.4 %
Result: glucose component UNAVAILABLE (RESULT_NOT_SCORABLE), healthScore = null.
The 2025-03 result must not produce 100.
```

Example of a valid score basis:

```text
BMI      <- current Profile
Lipids   <- report from 2026-05-15
Glucose  <- report from 2026-09-10
```

## Bounded values and comparators

Bounded values are never flattened.

A bounded value (`LT`, `LTE`, `GT`, `GTE`) may be used for a score component only if its entire possible interval maps to a single score band.

```text
NON_HDL_C < 130  -> score 100 (safe)
NON_HDL_C < 160  -> ambiguous -> component unavailable (stop; no older fallback)
```

Derived calculations (`TOTAL_CHOLESTEROL - HDL_C`) require both source comparators to be `EQ`. V1 does not implement interval arithmetic.

## Medications

Profile medications are free text. V1 does not classify medications and does not infer lipid-lowering therapy, diabetes treatment, or any treatment-adjusted score from them. Medications remain context only.

## Score basis

`scoreBasis` makes the score/report relationship visible to the user. It is part of the public response and always contains exactly 3 items in this fixed order:

```text
BMI, LIPIDS, GLUCOSE
```

| Field | Rule |
|-------|------|
| component | `BMI`, `LIPIDS`, or `GLUCOSE`. |
| status | `USED` or `UNAVAILABLE`. |
| points | Integer 0–100 when `USED`; `null` when `UNAVAILABLE`. |
| reason | `null` when `USED`; otherwise one reason code below. |
| sourceType | `PROFILE` or `MEDICAL_REPORT` when evidence was identified; `null` otherwise. |
| sourceReportId | Set only when `sourceType = MEDICAL_REPORT`. |
| reportDate | Effective date of the source report; set only when `sourceType = MEDICAL_REPORT`. |

Reason codes (neutral; no diagnostic wording):

| Reason | When |
|--------|------|
| `MISSING_PROFILE_DATA` | Age is missing or invalid (all 3 items), or height/weight is missing or invalid (BMI). |
| `AGE_NOT_ELIGIBLE` | Age is under 20 (all 3 items). |
| `BMI_NOT_SCORED` | BMI < 18.5. `sourceType = PROFILE`. |
| `NO_RECENT_RESULT` | No candidate with a usable value inside the evidence window. |
| `RESULT_NOT_SCORABLE` | The newest measured evidence cannot be scored (stop case). `sourceType = MEDICAL_REPORT` with the blocking report. |

`healthScore` is non-null if and only if all 3 items are `USED`.

`scoreBasis` never contains biomarker values. `scoreVersion` and `scoreHistory` stay internal.

V1 does not expose a public `scoreAsOfDate`, because Profile `updatedAt` does not indicate when weight/height were measured.

---

# Overall Status

The overall status is a simple non-diagnostic label generated by the backend.

Allowed values:

```text
GOOD
ATTENTION
INCOMPLETE
```

## Meaning

| Status | Meaning |
|--------|---------|
| GOOD | Recent processed health evidence does not currently show an informational concern requiring attention. It does not mean the user is medically healthy in every way. |
| ATTENTION | Recent processed health evidence contains at least one item that may need attention. |
| INCOMPLETE | No attention evidence exists, and no biomarker's newest measured result (completed reports from the last 24 months) has a flag. |

## Priority

```text
ATTENTION > INCOMPLETE > GOOD
```

```text
if attention evidence exists:
    ATTENTION
else if no biomarker's newest measured result
        (COMPLETED reports inside the evidence window) has a non-null flag:
    INCOMPLETE
else:
    GOOD
```

Profile data alone never yields `GOOD`.

Missing data must not hide a real finding that needs attention.

## Independence from Heart Health Score

Overall Status is not derived from the Heart Health Score. All of the following are valid:

```text
healthScore = 90,   overallStatus = ATTENTION
healthScore = null, overallStatus = GOOD
healthScore = null, overallStatus = ATTENTION
```

`healthScore == null` does not imply `overallStatus == INCOMPLETE`.

## Medical Report evidence

Overall Status uses broad recent medical evidence, not only the latest report.

For each canonical biomarker code:

- use only `COMPLETED` reports inside the evidence window;
- find the newest measured result using the report ordering above; measured = value present (a comparator is not required here, because flags come from Medical Reports);
- the newest measured result replaces older ones for that biomarker, even when its flag is `null`.

```text
old HGB = LOW, new HGB = NORMAL  ->  current HGB evidence = NORMAL
```

The older `LOW` result must not keep the status in `ATTENTION`.

Attention evidence: the newest measured result's flag is `LOW` or `HIGH`.

A `null` or `NORMAL` flag is not attention evidence.

```text
old HGB = LOW, new HGB measured with flag null  ->  not attention evidence
old HGB = LOW, new HGB with no value            ->  the old LOW still decides
```

## BMI evidence

Current Profile BMI (`age >= 20`, valid height and weight) may affect Overall Status independently from the Heart Health Score:

| BMI | Status evidence |
|-----|-----------------|
| < 18.5 | Attention evidence |
| 18.5 <= BMI < 30 | No attention evidence |
| >= 30 | Attention evidence |

A BMI of 25.0–29.9 is not attention evidence; it is reflected in the score (70 points). About 60% of Saudi adults have BMI >= 25, so a 25 threshold would keep most users in `ATTENTION` permanently.

This affects only the high-level status. It does not create a Health Alert unless the Alerts/Profile contract later defines one.

## Chronic conditions, medications, allergies, goals

- Chronic conditions do not automatically force `ATTENTION`; otherwise a stable chronic-condition user would stay in `ATTENTION` permanently. They are context for glucose scoring, AI context, and summary wording.
- Medications, allergies, and health goals do not change Overall Status in V1.

## Sensor evidence (target design)

Sensors belong in the target Overall Status design, not in the V1 Heart Health Score.

Overall Status may use sensor evidence only after the Sensor Readings feature owns ingestion, validation, normalization, quality, processed/daily summaries, and approved interpretation rules.

- `VALID` processed sensor evidence + an approved sensor rule may affect `overallStatus`.
- `INVALID` readings are never valid Health Summary evidence.
- Do not invent thresholds such as `HR > X`, `SpO2 < X`, or `stress > X` before the Sensor feature justifies and owns them.
- Operational conditions (`SENSOR_SYNC_STALE`, `DEVICE_DISCONNECTED`, `DEVICE_LOW_BATTERY`) do not make the user's health status `ATTENTION` by themselves.

## Alerts do not define health truth

Health Alerts are a user-facing projection of source truth.

- Overall Status must not be calculated from alert status (`UNREAD`, `READ`, `DISMISSED`) or alert severity (`LOW`, `MEDIUM`, `HIGH`).
- Dismissing an alert may make `activeAlerts = []`, but the underlying abnormal biomarker may still mean `overallStatus = ATTENTION`.
- Operational alerts (report processing failed, unsupported report, disconnected device, low battery, stale sensor sync) do not indicate poor health.

## Attention items

`attentionItems` lists the attention evidence behind `ATTENTION`.

```text
attentionItems is non-empty  <=>  overallStatus = ATTENTION
```

| Field | Rule |
|-------|------|
| type | `MEDICAL_REPORT` or `PROFILE_BMI`. |
| panel | The biomarker `panelType` for `MEDICAL_REPORT` (`null` when an older stored biomarker has no `panelType`); `null` for `PROFILE_BMI`. |
| count | Number of attention biomarkers in the group; `1` for `PROFILE_BMI`. |
| sourceReportId | Source report for `MEDICAL_REPORT`; `null` for `PROFILE_BMI`. |
| reportDate | Effective date of the source report for `MEDICAL_REPORT`; `null` for `PROFILE_BMI`. |

Grouping and order:

- Each attention biomarker belongs to the report that provided its newest valid evidence. `MEDICAL_REPORT` items are grouped by `(panel, sourceReportId)`.
- Order: `PROFILE_BMI` first, then `MEDICAL_REPORT` items by `reportDate` descending, then `panel` (lexical, `null` last), then `sourceReportId`.
- No biomarker values and no biomarker names in V1. Details remain in Medical Reports.

## Examples

```text
CBC completed this year, all measured biomarkers NORMAL, score components incomplete
-> healthScore = null, overallStatus = GOOD, attentionItems = []

Profile only, BMI 22, no completed report in the window
-> healthScore = null, overallStatus = INCOMPLETE

Profile only, BMI 27
-> healthScore = null, overallStatus = INCOMPLETE  (25.0–29.9 is not attention evidence)

Profile only, BMI 31
-> healthScore = null, overallStatus = ATTENTION, attentionItems = [PROFILE_BMI]

Only report is 30 months old and has a HIGH LDL flag
-> overallStatus = INCOMPLETE (outside the window); latestReportId and latestBiomarkers still show that report

2026-09 HbA1c 7.2 % flagged HIGH (no known diabetes) + older HbA1c 5.4 %
-> glucose UNAVAILABLE (RESULT_NOT_SCORABLE), healthScore = null,
   overallStatus = ATTENTION, attentionItems = [MEDICAL_REPORT, BLOOD_GLUCOSE, count 1]
```

The backend decides the status. Flutter must display the returned status only and must not calculate or override it.

---

# Active Alerts

`activeAlerts` is a dashboard copy of current informational alerts from `healthAlerts`.

- It contains only real persisted Health Alerts; Health Summary never fabricates alerts.
- `activeAlerts = []` is a normal state.
- Alert severity is application-level attention priority, not clinical emergency severity.

Allowed alert severity values:

```text
LOW
MEDIUM
HIGH
```

---

# Connected Devices Summary

Health Summary may include connected or recently synced device information.

Examples:

- RepoCare Band
- Optional stress sensor
- Optional external glucose source

Device identity/pairing belongs to Devices; reading processing belongs to Sensor Readings. Optional hardware transport details stay outside Health Summary.

Health Summary only stores dashboard-friendly device summary, computed from the user's `devices` documents on each read:

- `connectedDevices`: every device of the user whose status is `CONNECTED`, `SYNCED`, or `LOW_BATTERY`. `DISCONNECTED` and `UNKNOWN` devices are left out. Sorted by `lastSyncAt` descending, devices that never synced last. Each item carries `deviceId`, `deviceName`, `lastSyncAt`, and `status`.
- `lastSensorSync`: the latest `lastSyncAt` among those connected devices, or `null` when none has synced.
- Devices never affect `healthScore`, `scoreBasis`, `overallStatus`, `attentionItems`, or `latestSummary`.
- Only the `devices` collection is read. Google Health provider connections are not a Health Summary device source.

Connected-device summaries reuse the Devices status values `CONNECTED`, `SYNCED`, `DISCONNECTED`, `LOW_BATTERY`, and `UNKNOWN`; Health Summary must not invent a separate status enum.

---

# Latest Summary Wording

`latestSummary` is deterministic backend wording in V1. No AI is required to generate it, and Health Summary does not depend on AI Chat or Report Insights.

It names what is missing and which panels may need attention, so the user knows what to do next. It contains no biomarker values; the Heart Health Score number itself may appear.

## Composition

Sentences, in this order:

1. **Score** (when `healthScore` is non-null): "Your estimated Heart Health Score is {score}/100."
2. **Status**:
   - `GOOD`: "Your recent results are within their reference ranges."
   - `ATTENTION`: one sentence per attention item, for the first 2 items in `attentionItems` order; if more remain: "Results in {n} more panel may need attention." when n = 1, otherwise "Results in {n} more panels may need attention." n is the number of remaining attention items.
     - `MEDICAL_REPORT`: "{count} result in your {panel label} may need attention." when count = 1, otherwise "{count} results in your {panel label} may need attention." When `panel` is `null`: "in a recent report" instead of "in your {panel label}".
     - `PROFILE_BMI`: "Your BMI may need attention."
   - `INCOMPLETE`: "Not enough recent health data is available yet to generate a complete health summary."
3. **Missing score components** (when `healthScore` is null), from `scoreBasis` in order:
   - Age missing (all items `MISSING_PROFILE_DATA`): "Add your age, height, and weight to your profile to calculate your Heart Health Score."
   - `AGE_NOT_ELIGIBLE`: "The Heart Health Score is available for adults aged 20 and over."
   - Otherwise, one combined sentence "Add {items} to calculate your Heart Health Score." built in `scoreBasis` order and joined as "A", "A and B", or "A, B, and C", from:
     - BMI `MISSING_PROFILE_DATA`: "your height and weight to your profile"
     - LIPIDS `NO_RECENT_RESULT`: "a recent lipid profile"
     - GLUCOSE `NO_RECENT_RESULT`: "a recent HbA1c or fasting glucose result" (known diabetes: "a recent HbA1c result")
   - Then, after the "Add" sentence, one sentence per item in `scoreBasis` order:
     - BMI `BMI_NOT_SCORED`: "The Heart Health Score does not use your current BMI range."
     - LIPIDS `RESULT_NOT_SCORABLE`: "Your latest lipid result can't be used for the Heart Health Score."
     - GLUCOSE `RESULT_NOT_SCORABLE`: "Your latest glucose result can't be used for the Heart Health Score."

Panel labels:

| panelType | Label |
|-----------|-------|
| CBC | blood count (CBC) |
| LFT | liver function tests (LFT) |
| KFT | kidney function tests (KFT) |
| LIPID_PROFILE | lipid profile |
| BLOOD_GLUCOSE | blood glucose tests |

## Reference wording

| Case | Wording |
|------|---------|
| GOOD + score | "Your estimated Heart Health Score is 87/100. Your recent results are within their reference ranges." |
| ATTENTION + score | "Your estimated Heart Health Score is 87/100. 1 result in your blood glucose tests may need attention." |
| GOOD without score | "Your recent results are within their reference ranges. Add a recent lipid profile to calculate your Heart Health Score." |
| ATTENTION without score | "3 results in your blood count (CBC) may need attention. Add a recent lipid profile and a recent HbA1c or fasting glucose result to calculate your Heart Health Score." |
| Empty / new user | "Not enough recent health data is available yet to generate a complete health summary. Add your age, height, and weight to your profile to calculate your Heart Health Score." |

Exact final wording may be refined during implementation, but the deterministic behavior is fixed: the text names unavailable components and attention panels and never contains biomarker values.

---

# Health Score History

Health Summary keeps a bounded Health Score history inside the existing `healthSummary` model/document. It is internal backend data and the source for Trends; it is not part of the public Health Summary response.

History item:

```json
{
  "date": "2026-09-27",
  "score": 82,
  "scoreVersion": "REPOCARE_HS_V1"
}
```

Rules:

- Use the Asia/Riyadh calendar day.
- History items are written only on days when the summary is computed (see Compute on Read). Days without a computation have no item.
- One item per day; same-day recalculation replaces that day's item.
- If the current day's score becomes `null` after recalculation, remove today's item; do not delete older valid days.
- Never store `0` as a substitute for an unavailable score.
- Keep approximately the latest 90 daily items.
- No separate history collection and no historical backfill.
- Do not invent historical points from the current snapshot.
- Never compare points generated by different score versions. When the score version changes, start a new history for the new version instead of mixing versions in Trends.

---

# Compute on Read

The summary is computed when it is read:

```text
GET /api/v1/health-summary
    ->
HealthSummaryGenerationService.rebuild(uid)
    ->
read current source truth (Profile, COMPLETED reports, active alerts)
    ->
compute one coherent Health Summary snapshot
    ->
persist snapshot + today's history item
    ->
return the snapshot
```

- Source features (Profile, Medical Reports, Health Alerts, Devices, and future Sensor/Meal features) do not call Health Summary. Their committed data is picked up on the next read.
- AI context uses the same computation path, not a stale stored copy (see Relationship With RAG).
- Concurrent reads on the same day: last write wins. The same-day history item is replaced, so repeated computation is idempotent.
- No event bus, queue, complex async orchestration, separate aggregation service, or public rebuild endpoint is required.

---

# Failure Isolation

- A Health Summary failure must never change source-feature truth. A report that is `COMPLETED` stays `COMPLETED`.
- If computation or persistence fails, `GET` returns the last persisted snapshot unchanged; `lastUpdated` is not updated.
- If no snapshot exists, `GET` returns the deterministic empty state.
- Never persist a partial document.
- No retry queue is required in V1.

---

# Empty State

The empty state is what the computation produces for a user with no profile data, no `COMPLETED` reports, and no connected devices (a user with connected devices gets the same values except `connectedDevices` and `lastSensorSync`). It is also returned when computation fails and no snapshot exists; in that case `lastUpdated = null`.

```text
healthScore       = null
scoreBasis        = [BMI, LIPIDS, GLUCOSE], each UNAVAILABLE / MISSING_PROFILE_DATA,
                    points = null, sourceType = null
overallStatus     = INCOMPLETE
attentionItems    = []
latestSummary     = "Not enough recent health data is available yet to generate a complete health summary.
                     Add your age, height, and weight to your profile to calculate your Heart Health Score."
latestReportId    = null
latestReportDate  = null
latestBiomarkers  = []
activeAlerts      = []
connectedDevices  = []
lastSensorSync    = null
lastUpdated       = null (no snapshot), or the computation time when this state was computed and persisted
```

Health Summary must not fabricate a synthetic alert (such as `alert_incomplete_profile`) in the empty state. A real Profile alert may appear in `activeAlerts` only after the Profile/Alerts features officially implement that source rule.

---

# Dashboard Usage

The Flutter dashboard uses Health Summary as its main lightweight source.

The dashboard may display:

- Heart Health Score availability and value
- Score basis (which components were used or are missing)
- Overall status and attention items
- Short summary text
- Latest report highlight
- Biomarker highlights
- Active alerts
- Device sync status

Flutter must display score availability and overall status separately. A `null` Heart Health Score must not be treated as meaning the whole summary is incomplete; `overallStatus` alone carries that meaning.

Flutter should not scan all reports or sensor readings to build the dashboard, and must never calculate the score or status.

---

# Relationship With Trends

Trends consumes Health Score history from Health Summary; it does not calculate the score. History items exist only for days on which the summary was computed. Only points with the same `scoreVersion` are compared. See `shared/domain/trends.md`.

---

# Relationship With RAG

Health Summary can be used as a high-level context source for the AI module.

AI context must use the same computation path as `GET /api/v1/health-summary` (`HealthSummaryGenerationService.rebuild(uid)` through the Health Summary service), not a stale stored copy.

Allowed AI context from Health Summary:

- healthScore
- scoreBasis
- overallStatus
- attentionItems
- latestSummary
- latestBiomarkers (with `valueComparator`)
- activeAlerts
- connectedDevices
- lastSensorSync
- lastUpdated

AI consumers must:

- treat `healthScore` as the Heart Health Score: an estimated score based only on the supported V1 factors (BMI, non-HDL cholesterol, glucose), not overall clinical health;
- not assume `healthScore == null` means `INCOMPLETE`;
- accept `activeAlerts = []` as normal;
- ground bounded biomarker values as bounded, never as exact values;
- not calculate or recalculate the Heart Health Score or Overall Status.

`scoreHistory` and `scoreVersion` are backend/internal Trends concerns and are not required AI context.

Not allowed:

- Raw Firestore documents
- Raw extracted text
- Firebase Storage paths
- Credentials
- Internal processing metadata

AI responses must remain non-diagnostic.

---

# Business Rules

## Ownership Rules

- Every health summary belongs to exactly one authenticated Firebase UID.
- Users may only access their own health summary.
- Backend enforces ownership.
- Flutter must not enforce ownership as the source of truth.

---

## Read Rules

- Flutter can read the health summary only through backend APIs.
- Flutter must not read the `healthSummary` collection directly.
- Each read computes the summary from current source truth; on failure the last persisted snapshot or the empty state is returned.

---

## Write Rules

- Flutter must never create or update health summaries directly.
- Health Summary is generated and updated by backend services only, when the summary is read.
- Other backend features do not call Health Summary.

---

## Calculation Rules

- Heart Health Score and Overall Status are calculated by backend services only.
- Flutter must not calculate health score, overall status, or biomarker flags.
- AI must not calculate health score or overall status.
- Health score must be informational only.

---

## Safety Rules

- Health Summary must not diagnose diseases, including diabetes.
- Health Summary must not prescribe medication.
- Health Summary must not replace healthcare professionals.
- Health Summary must not claim emergency detection.
- Health Summary should encourage professional consultation when appropriate.
- Alerts are informational and should not be presented as clinical emergencies.
- Reason codes and summary wording stay neutral and non-diagnostic.

---

# Relationships With Other Components

| Component | Relationship |
|----------|--------------|
| Profile | Provides age, height, weight, chronic conditions, and context. |
| Medical Reports | Provides completed biomarkers, panel types, flags, comparators, and report dates. |
| Health Alerts | Provides active informational alerts (dashboard copy). |
| Sensor Readings | Future: provides processed readings and sync status. |
| Devices | Provides `connectedDevices` and `lastSensorSync` from the `devices` collection. |
| Meal Analysis | Future: may provide nutrition summaries if approved as a source. |
| Trends | Consumes versioned Health Score history. |
| AI Module | May consume Health Summary as high-level RAG context through the same computation path. |
| Flutter Dashboard | Displays Health Summary DTO. |
| Firestore | Stores the generated `healthSummary` document. |

---

# Known Limitations

- **Reference intervals and flags.** Reference intervals cover about 95% of healthy people, so panels with many analytes (for example CBC) often contain at least one `LOW`/`HIGH` flag. Overall Status reacts to any such flag. This matches Health Alerts, which also alert on any `LOW`/`HIGH` flag, so status and alerts stay consistent.
- **Static age.** Profile stores age as a static integer entered by the user. It does not advance with time. Not changed in V1.
- **Free-text diabetes detection.** Known diabetes is matched from free-text chronic conditions. Entries such as "gestational diabetes" also match; unusual spellings may be missed.
- **Latest report is not windowed.** `latestBiomarkers` may show flags from a report older than 24 months, while that report does not count toward the status, score, or attention items.
- **Partial Life's Essential 8.** Blood pressure, diet, physical activity, nicotine exposure, and sleep are not scored. The Heart Health Score is not an official Life's Essential 8 score. No lipid-treatment decrement is applied.
- **Writes on read.** Every successful read, including reads made for AI context, writes the snapshot. This is acceptable for V1 traffic.

---

# Deferred

The following are explicitly out of V1:

- Pediatric Heart Health Score
- Medication classification and lipid-treatment adjustment
- Full official Life's Essential 8 scoring
- Diet, activity, nicotine, and sleep scoring
- Blood-pressure scoring until a valid source exists
- Statistical composite models
- Numeric penalties for CBC/LFT/KFT or sensors
- Interval arithmetic for derived bounded values
- Health Score backfill
- Public rebuild endpoint
- Event bus / queue / retry orchestration
- Separate Health Score history collection
- AI-generated Health Summary wording
- AI calculation of health score or status
- Biomarker names or values in `attentionItems`

---

# Future Extensions

Future improvements may include:

- Additional evidence-backed score components.
- Approved sensor interpretation rules for Overall Status.
- Per-category scores.
- Better alert prioritization.
- Weekly or monthly health summary.
- More detailed RAG context packaging.
- OpenAPI-generated contracts.

---

# Decision Log 2026-10-10

Review of 2026-10-10. The score tables were verified against published Life's Essential 8 scoring (BMC Medicine 2023, doi:10.1186/s12916-023-02824-8) and the essential8 reference implementation; the ADA glucose thresholds were verified.

| ID | Decision | Rationale / source |
|----|----------|--------------------|
| D1 | The newest measured evidence decides each component; skip older only when the newer candidate has no usable value; stop when it cannot be scored. | Fixes a masking bug: an older normal result could hide a newer out-of-range result. |
| D2 | 24-month evidence window by effective date (Asia/Riyadh, inclusive); latest report display not windowed. | ADA: retest at least every 3 years after normal results; 2018 AHA/ACC: lipid reassessment every 4–6 years. 24 months is stricter than both. |
| D3 | BMI is status attention evidence only when < 18.5 or >= 30. | About 60% of Saudi adults have BMI >= 25 (WHO EMHJ 2023); 25–29.9 is already reflected as 70 score points. |
| D4 | Biomarker flags in Overall Status unchanged; limitation documented. | Keeps status consistent with Health Alerts, which alert on any `LOW`/`HIGH` flag. |
| D5 | INCOMPLETE = no attention evidence and no biomarker whose newest measured result per biomarker (in-window completed reports) has a non-null flag; superseded results never count. Profile alone never yields GOOD. | Removes the undefined "meaningful evidence" test. |
| D6 | Compute on read: GET rebuilds, persists, returns; failure returns the last snapshot; source features do not call Health Summary; AI uses the same path. | Removes trigger wiring across features and guarantees fresh data. |
| D7 | `latestSummary` names unavailable components and attention panels; no biomarker values. | Tells the user what to do next. |
| D8 | Known diabetes matched from chronic conditions with English/Arabic terms and prediabetes/insipidus exclusions; static age documented. | Profile data is free text; prevents prediabetes and diabetes insipidus from being treated as diabetes. |
| D9 | User-facing name "Heart Health Score"; 3 of 4 Life's Essential 8 health factors; no lipid-treatment decrement. | Accurate description of what is measured; medications are free text. |
| D10 | New public `scoreBasis` (3 items, fixed order, neutral reason codes); replaces the internal-provenance rule. | Makes the score/report relationship visible. |
| D11 | New public `attentionItems`, grouped by panel and report; non-empty iff `ATTENTION`. | Makes the status/report relationship visible without exposing values. |

# Decision Log 2026-11-26

Feature review session 2 (`docs/FEATURE_REVIEW_2026-11.md`).

| ID | Decision | Rationale / source |
|----|----------|--------------------|
| D12 | The `GOOD` sentence is "Your recent results are within their reference ranges." (the word "provided" was removed). | Review finding HS-1: a lipid or glucose result can be `NORMAL` because of RepoCare's built-in bands (`referenceSource = NONE`) or a trusted fallback range, when the report printed no range. Same rule as Report Insights (RI-1). |
