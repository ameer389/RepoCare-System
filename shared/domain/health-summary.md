# Health Summary Domain Design

---

# Document Information

## Purpose

This document defines the domain design of the Health Summary feature in RepoCare.

It describes what the health summary represents, what data sources it uses, how the Health Score and Overall Status are derived, when the summary updates, what business rules apply, and how it relates to the dashboard, Trends, and AI retrieval.

This document does not define API endpoints, DTO shapes, Flutter UI implementation, or backend code.

---

## Scope

This document covers:

- Health summary purpose
- Source data
- Summary components
- Latest report and biomarker highlight selection
- Health Score V1 methodology
- Overall Status rules
- Latest summary wording
- Health Score history
- Rebuild strategy, triggers, and failure isolation
- Empty state
- Relationship with dashboard, Trends, and AI RAG context
- Feature boundaries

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

Instead of making the dashboard scan all reports, sensor readings, health alerts, devices, and meal analyses every time, the backend maintains a persisted, dashboard-ready projection in the `healthSummary` collection.

The Health Summary is generated and updated only by backend services.

Flutter reads the summary through backend APIs and displays it in the dashboard.

Health Summary is informational only.

It does not diagnose diseases, prescribe treatment, replace healthcare professionals, or provide emergency medical decisions.

Health Summary is backend-owned, read-only from Flutter, based only on processed and validated source facts, and independent from AI for Health Score, Overall Status, and summary wording.

---

# Feature Boundaries

## Health Summary Owns

The Health Summary feature owns:

- Dashboard health summary data
- Overall informational health status
- Health Score value and its calculation
- Latest report summary
- Latest important biomarker highlights
- Dashboard copy of active alerts
- Connected device summary
- Last sensor sync information
- Health Score daily history
- Summary rebuild rules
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

Health Summary consumes processed source data and stores a dashboard-ready summary.

---

# Source Data

Health Summary may use processed data from the following sources.

| Source | Usage |
|--------|-------|
| `healthProfiles` | Age, height, weight, chronic conditions (Health Score eligibility, BMI, glucose rules, context). |
| `medicalReports` | `COMPLETED` reports, structured biomarkers, flags, comparators, report dates. |
| `healthAlerts` | Active informational alerts (dashboard copy only). |
| `sensorReadings` | Processed readings and sync information, once the Sensor feature owns validated processed data. |
| `devices` | Connected device summary, once the Devices feature owns device state. |
| `mealAnalyses` | Nutrition summaries, only if/when Meal Analysis becomes an approved Health Summary source. |

## V1 practical sources

The first implementation relies on:

- Profile
- Medical Reports
- Health Alerts

Sensor, Device, and Meal fields stay in the contract and projection, but remain empty/null until their source feature owns validated processed data.

The Health Score and Overall Status do not use the same inputs. See the sections below.

## Source data rules

Health Summary must use processed and validated data only.

The `healthAlerts` collection is the alert source of truth. `healthSummary.activeAlerts` is only a lightweight dashboard copy/cache.

Health Summary must not use raw Firestore documents directly as AI input.

It must not expose raw extracted text, Firebase Storage paths, or internal processing metadata.

---

# Health Summary Components

A health summary contains the following components:

| Component | Description |
|----------|-------------|
| healthScore | Estimated informational Health Score (0–100) from the supported V1 factors, or `null`. |
| overallStatus | General non-diagnostic status label: `GOOD`, `ATTENTION`, or `INCOMPLETE`. |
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
| score provenance | Source of each Health Score component, for testing/debugging. |

---

# Report Ordering

Wherever Health Summary selects among Medical Reports, it uses only `COMPLETED` reports and this deterministic ordering:

```text
reportDate DESC
processedAt DESC
uploadedAt DESC
reportId (lexical, deterministic tie-break)
```

Upload order alone must not be used.

---

# Latest Report

`latestReportId`, `latestReportDate`, and `latestBiomarkers` are based on the single latest `COMPLETED` medical report selected with the ordering above.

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
3. Preserve original report order as much as possible within each group.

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

# Health Score

## Direction

The Health Score is an estimated, informational indicator based only on a small set of evidence-backed factors.

It is not a percentage of normal biomarkers and it does not try to combine every available source into one number. No trustworthy single formula combines Profile, CBC, LFT, KFT, Lipids, Glucose, and Sensors into one general health score.

Therefore:

```text
Health Score   = evidence-backed numeric subset only
Overall Status = broader multi-source health context
```

The Health Score must be described as an estimated/informational score based on the currently available supported factors.

It must not be presented as:

- a diagnosis
- complete overall clinical health
- an official Life's Essential 8 score
- mortality risk
- a validated whole-person health index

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

For users younger than 20, or with no valid age:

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
- **Derived (Health Score only):** `TOTAL_CHOLESTEROL - HDL_C`.

Derived non-HDL is allowed only when:

- both values come from the same Medical Report;
- both values are present and finite;
- both comparators are `EQ`;
- both units are compatible and supported (canonical mg/dL).

Rules:

- Do not derive across two different reports.
- Do not persist the derived value as a Medical Reports biomarker. The Medical Reports rule "no derived biomarkers" is unchanged; the derived value is only a Health Score calculation input.
- Newest valid evidence wins between direct and derived evidence.
- If direct and derived evidence belong to the same report/effective date, prefer direct `NON_HDL_C`.

Example:

```text
2026-09-20 -> TOTAL_CHOLESTEROL + HDL_C  (derivable non-HDL)
2026-08-01 -> direct NON_HDL_C
Result: use the 2026-09-20 evidence.
```

## Glucose component

RepoCare must not diagnose diabetes from a lab result.

Known diabetes in V1 comes only from Profile:

```text
chronicConditions contains "Diabetes"   (case-insensitive, trimmed match)
```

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

### User with known diabetes

Uses `HBA1C` only.

| HbA1c (%) | Score |
|-----------|-------|
| < 7.0 | 40 |
| 7.0 – 7.9 | 30 |
| 8.0 – 8.9 | 20 |
| 9.0 – 9.9 | 10 |
| >= 10 | 0 |

If only fasting glucose is available for a user with known diabetes:

```text
Glucose component = unavailable
```

No other diabetic scoring table is defined.

## Latest valid evidence selection

Core rule:

> Use the latest **valid** evidence for each Health Score component independently.

- Components do not need to come from the same report or the same date.
- BMI comes from the current Profile; Lipids and Glucose come from `COMPLETED` Medical Reports.
- Medical Report candidates are evaluated newest to oldest using the report ordering above.
- If the newest candidate cannot be safely scored, continue searching older candidates.

Example of a valid score basis:

```text
BMI      <- current Profile
Lipids   <- report from 2026-05-15
Glucose  <- report from 2026-09-10
```

Glucose tie-break for users without known diabetes: newest valid evidence wins; when HbA1c and fasting glucose have the same effective date, prefer:

```text
HBA1C > GLUCOSE_FASTING
```

This is a deterministic RepoCare implementation rule, not a claim that HbA1c is universally superior.

## Bounded values and comparators

Bounded values are never flattened.

A bounded value (`LT`, `LTE`, `GT`, `GTE`) may be used for a score component only if its entire possible interval maps to a single score band.

```text
NON_HDL_C < 130  -> score 100 (safe)
NON_HDL_C < 160  -> ambiguous -> component unavailable from this candidate
```

Derived calculations (`TOTAL_CHOLESTEROL - HDL_C`) require both source comparators to be `EQ`. V1 does not implement interval arithmetic.

## Medications

Profile medications are free text. V1 does not classify medications and does not infer lipid-lowering therapy, diabetes treatment, or any treatment-adjusted score from them. Medications remain context only.

## Score provenance

The calculation retains internal provenance for testing/debugging, for example:

```text
BMI:      sourceType = PROFILE_CURRENT_STATE
LIPIDS:   sourceType = MEDICAL_REPORT, sourceReportId, sourceReportDate, directOrDerived
GLUCOSE:  sourceType = MEDICAL_REPORT, sourceReportId, sourceReportDate, biomarkerCode
```

Provenance is not part of the public Health Summary response. V1 does not expose a public `scoreAsOfDate`, because Profile `updatedAt` does not indicate when weight/height were measured.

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
| GOOD | Available processed health evidence does not currently show an informational concern requiring attention. It does not mean the user is medically healthy in every way. |
| ATTENTION | Current processed health evidence contains at least one item that may need attention. |
| INCOMPLETE | No current attention evidence exists, and there is not enough usable health evidence for a meaningful summary. |

## Priority

```text
ATTENTION > INCOMPLETE > GOOD
```

```text
if current attention evidence exists:
    ATTENTION
else if insufficient meaningful health evidence:
    INCOMPLETE
else:
    GOOD
```

Missing data must not hide a real finding that needs attention.

## Independence from Health Score

Overall Status is not derived from the Health Score. All of the following are valid:

```text
healthScore = 90,   overallStatus = ATTENTION
healthScore = null, overallStatus = GOOD
healthScore = null, overallStatus = ATTENTION
```

`healthScore == null` does not imply `overallStatus == INCOMPLETE`.

## Medical Report evidence

Overall Status uses broad current medical evidence, not only the latest report.

For each canonical biomarker code:

- use only `COMPLETED` reports;
- find the newest valid measured evidence using the report ordering above;
- the newest valid state replaces older state for that biomarker.

```text
old HGB = LOW, new HGB = NORMAL  ->  current HGB evidence = NORMAL
```

The older `LOW` result must not keep the status in `ATTENTION`.

Attention evidence: the latest valid flag is `LOW` or `HIGH`.

A `null` flag is not attention evidence.

## BMI evidence

Current Profile BMI (`age >= 20`, valid height and weight) may affect Overall Status independently from the Health Score:

| BMI | Status evidence |
|-----|-----------------|
| < 18.5 | Attention evidence |
| 18.5 <= BMI < 25 | No attention evidence |
| >= 25 | Attention evidence |

This affects only the high-level status. It does not create a Health Alert unless the Alerts/Profile contract later defines one.

## Chronic conditions, medications, allergies, goals

- Chronic conditions do not automatically force `ATTENTION`; otherwise a stable chronic-condition user would stay in `ATTENTION` permanently. They are context for glucose scoring, AI context, and summary wording.
- Medications, allergies, and health goals do not change Overall Status in V1.

## Sensor evidence (target design)

Sensors belong in the target Overall Status design, not in the V1 Health Score.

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

## Examples

```text
CBC completed, current measured biomarkers normal, Health Score components incomplete
-> healthScore = null, overallStatus = GOOD

Profile only, BMI normal, no usable completed medical evidence
-> healthScore = null, overallStatus = INCOMPLETE

Profile only, BMI >= 25
-> healthScore = null, overallStatus = ATTENTION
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

Health Summary only stores dashboard-friendly device summary. In V1 `connectedDevices = []` and `lastSensorSync = null` until those source features own validated data.

Connected-device summaries reuse the Devices status values `CONNECTED`, `SYNCED`, `DISCONNECTED`, `LOW_BATTERY`, and `UNKNOWN`; Health Summary must not invent a separate status enum.

---

# Latest Summary Wording

`latestSummary` is deterministic backend wording in V1. No AI is required to generate it, and Health Summary does not depend on AI Chat or Report Insights.

It composes a short executive summary from:

1. Health Score availability/state.
2. Overall health evidence.
3. Missing or important context.

It must not expose raw medical-report internals or overstate diagnosis, and it prefers general wording over repeating biomarker values (those already exist in `latestBiomarkers`, `activeAlerts`, and Medical Reports).

Reference wording:

| Case | Wording |
|------|---------|
| GOOD + score | "Your available health data is generally within expected ranges. Your estimated Health Score is 86/100 based on the currently available weight, lipid, and glucose factors." |
| ATTENTION + score | "Your estimated Health Score is 86/100 based on the currently available score factors. Some of your available health data may need attention." |
| GOOD without score | "Your available medical data does not currently show results outside their provided reference ranges. More data is needed to calculate your Health Score." |
| ATTENTION without score | "Some of your available health data may need attention. More data is needed to calculate your Health Score." |
| Empty / INCOMPLETE | "Not enough health data is available yet to generate a complete health summary." |

Exact final wording may be refined during implementation, but the deterministic behavior is fixed.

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
- One item per day; same-day recalculation replaces that day's item.
- If the current day's score becomes `null` after recalculation, remove today's item; do not delete older valid days.
- Never store `0` as a substitute for an unavailable score.
- Keep approximately the latest 90 daily items.
- No separate history collection and no historical backfill.
- Do not invent historical points from the current snapshot.
- Never compare points generated by different score versions. When the score version changes, start a new history for the new version instead of mixing versions in Trends.

---

# Rebuild Strategy

Health Summary uses a simple full rebuild instead of incremental patch rules:

```text
source truth changes
    ->
HealthSummaryGenerationService.rebuild(uid)
    ->
read current committed source truth
    ->
recalculate one coherent Health Summary snapshot
    ->
persist snapshot
```

No event bus, queue, complex async orchestration, or separate aggregation service is required.

No public rebuild endpoint is required.

---

# Update Triggers

Source changes that may request a rebuild:

- Profile created/updated
- Medical Report completed
- Medical Report failed
- Medical Report unsupported
- Medical Report deleted
- Health Alert created, read, dismissed, or removed/reconciled
- Processed Sensor summary changes (when the Sensor feature becomes active)
- Relevant Device state changes (when the Device summary is active)
- Meal Analysis completion (if/when it becomes a Health Summary source)

A rebuild may be needed even when score/status do not change, to refresh `activeAlerts`, `latestSummary`, the latest report projection, and device/sensor fields.

## Source workflow ordering

Health Summary runs downstream from source truth and reads already committed data. Example for Medical Report success:

```text
1. persist COMPLETED report
2. reconcile report-related Health Alerts
3. rebuild Health Summary
```

---

# Failure Isolation

Health Summary refresh is downstream and best-effort.

- A Health Summary failure must never roll back or change source-feature truth. A report that is `COMPLETED` stays `COMPLETED` even if the rebuild fails.
- If a previous snapshot exists and a rebuild fails, keep the previous complete snapshot (it may be temporarily stale).
- Never persist a partial document.
- If no snapshot exists, `GET` returns the deterministic empty/incomplete fallback.
- A failed rebuild must not update `lastUpdated`.
- No retry queue is required in V1.

---

# Empty State

When no persisted usable summary exists, the backend returns:

```text
healthScore       = null
overallStatus     = INCOMPLETE
latestSummary     = "Not enough health data is available yet to generate a complete health summary."
latestReportId    = null
latestReportDate  = null
latestBiomarkers  = []
activeAlerts      = []
connectedDevices  = []
lastSensorSync    = null
lastUpdated       = null
```

Health Summary must not fabricate a synthetic alert (such as `alert_incomplete_profile`) in the empty state. A real Profile alert may appear in `activeAlerts` only after the Profile/Alerts features officially implement that source rule.

---

# Dashboard Usage

The Flutter dashboard uses Health Summary as its main lightweight source.

The dashboard may display:

- Health Score availability and value
- Overall status
- Short summary text
- Latest report highlight
- Biomarker highlights
- Active alerts
- Device sync status

Flutter must display score availability and overall status separately. A `null` Health Score must not be treated as meaning the whole summary is incomplete; `overallStatus` alone carries that meaning.

Flutter should not scan all reports or sensor readings to build the dashboard, and must never calculate the score or status.

---

# Relationship With Trends

Trends consumes Health Score history from Health Summary; it does not calculate the score. Only points with the same `scoreVersion` are compared. See `shared/domain/trends.md`.

---

# Relationship With RAG

Health Summary can be used as a high-level context source for the AI module.

Allowed AI context from Health Summary:

- healthScore
- overallStatus
- latestSummary
- latestBiomarkers (with `valueComparator`)
- activeAlerts
- connectedDevices
- lastSensorSync
- lastUpdated

AI consumers must:

- treat `healthScore` as an estimated score based only on the supported V1 factors (BMI, non-HDL cholesterol, glucose), not overall clinical health;
- not assume `healthScore == null` means `INCOMPLETE`;
- accept `activeAlerts = []` as normal;
- ground bounded biomarker values as bounded, never as exact values;
- not calculate or recalculate the Health Score or Overall Status.

`scoreHistory`, `scoreVersion`, and score provenance are backend/internal Trends concerns and are not required AI context.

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
- If no summary exists, the backend returns the deterministic empty state.

---

## Write Rules

- Flutter must never create or update health summaries directly.
- Health Summary is generated and updated by backend services only.
- Other backend features may request a rebuild after completing and committing their workflows.

---

## Calculation Rules

- Health Score and Overall Status are calculated by backend services only.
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

---

# Relationships With Other Components

| Component | Relationship |
|----------|--------------|
| Profile | Provides age, height, weight, chronic conditions, and context. |
| Medical Reports | Provides completed biomarkers, flags, comparators, and report dates. |
| Health Alerts | Provides active informational alerts (dashboard copy). |
| Sensor Readings | Future: provides processed readings and sync status. |
| Devices | Future: provides device summary. |
| Meal Analysis | Future: may provide nutrition summaries if approved as a source. |
| Trends | Consumes versioned Health Score history. |
| AI Module | May consume Health Summary as high-level RAG context. |
| Flutter Dashboard | Displays Health Summary DTO. |
| Firestore | Stores the generated `healthSummary` document. |

---

# Deferred

The following are explicitly out of V1:

- Pediatric Health Score
- Medication classification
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
