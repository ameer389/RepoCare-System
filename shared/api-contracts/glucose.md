# Glucose API Contract (sources, history, analytics, CareLink CSV import)

## Implementation status

- `GET /api/v1/glucose/sources`, `GET /api/v1/glucose/history`: `IMPLEMENTED` (Glucose Intelligence Phase 4). Always
  registered: they only read the authenticated user's own stored data.
- `POST /api/v1/glucose/imports/carelink-csv`: `IMPLEMENTED` (Phase 4), behind
  `REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED` (default `false`). When off, the route returns `404`.
- Nightscout routes: `shared/api-contracts/nightscout.md` (unchanged).
- `GET /api/v1/glucose/analytics`: `IMPLEMENTED` (Phase 5). Always registered; read-only over the user's own data.
- `GET /api/v1/glucose/analytics/compare`: `IMPLEMENTED` (Phase 7). Always registered; read-only; additive (the
  `/analytics` response is unchanged).
- Meal intelligence `/api/v1/glucose/meals/**`: `IMPLEMENTED` (Phase 6), behind `REPOCARE_GLUCOSE_MEALS_ENABLED`
  (default `false`). Contract: `shared/api-contracts/glucose-meals.md`.
- PDF report parsing: `NOT PLANNED`. The official CareLink report is only an external validation reference
  (`docs/GLUCOSE_INTELLIGENCE_PHASE5.md` §9.3).

## Overview

Glucose Insights shows one history for every source a user has: a Nightscout connection (synchronized) and CareLink
Personal CSV exports (imported). Each source keeps its own canonical records in `glucoseReadings`,
`glucoseTreatments` and `glucoseSources` (`docs/GLUCOSE_INTELLIGENCE_PHASE2.md`). Overlapping data of different sources
is reconciled only when reading (`CrossSourceReconciler`): one real measurement or dose is counted once, and values
that disagree are not counted. Stored data is never changed by reading. Responses contain no device serial numbers,
file names, patient details or credentials.

# Authentication

Every endpoint requires `Authorization: Bearer <Firebase ID token>`. The user is always the token's uid; a uid in a
parameter or body is ignored.

# Error format

The standard envelope. A contract code is in `errors[0].message`; `errors[0].field` is `carelinkCsv` (import) or
`glucose` (reads):

```json
{ "success": false, "message": "Human-readable text.", "data": null,
  "errors": [ { "field": "carelinkCsv", "message": "NOT_A_CARELINK_EXPORT" } ], "timestamp": "..." }
```

# Endpoints

## GET /api/v1/glucose/sources

Every stored glucose source of the user, ordered by provider then source id. `Cache-Control: no-store`.

```json
{ "sources": [
  { "provider": "NIGHTSCOUT", "sourceId": "site-1a2b3c4d5e6f7a8b", "kind": "SYNC", "timeZone": null,
    "readings":   { "coverageFrom": "...", "coverageTo": "...", "lastSuccessAt": "...",
                    "lastRun": { "at": "...", "status": "SUCCEEDED", "received": 18, "accepted": 1,
                                 "duplicate": 17, "rejected": 0, "failed": 0 } },
    "treatments": { "coverageFrom": "...", "coverageTo": "...", "lastSuccessAt": "...", "lastRun": { } } },
  { "provider": "CARELINK_CSV", "sourceId": "d0f3…(25 chars)", "kind": "IMPORT", "timeZone": "Asia/Riyadh",
    "readings": { }, "treatments": { } } ] }
```

- `kind`: `SYNC` (a connection that can update itself) or `IMPORT` (changes only when the user imports again; never
  live).
- `coverageFrom` / `coverageTo`: observation times of the stored records, not the import or sync time.
- `lastSuccessAt`: the last complete import or synchronization of that collection.
- `timeZone`: imports only, the IANA zone the latest stored reading was read in.
- `sourceId`: for CareLink, a per-user pseudonym of the pump (never its serial number).

## GET /api/v1/glucose/history

Query: `from`, `to` (ISO-8601 instants, optional). Default: the 24 h before now. `to - from` must be positive and at
most 31 days; otherwise `400 INVALID_RANGE`.

```json
{ "from": "...", "to": "...", "dataFrom": "2026-10-01T21:00:00Z", "dataTo": "2026-10-30T20:55:00Z",
  "readings":      [ { "recordedAt": "...", "value": 124.0, "unit": "mg/dL", "provider": "CARELINK_CSV" } ],
  "meterReadings": [ { "recordedAt": "...", "value": 118.0, "unit": "mg/dL", "provider": "CARELINK_CSV" } ],
  "treatments":    [ { "occurredAt": "...", "type": "BOLUS", "carbsGrams": null, "insulinUnits": 3.85,
                       "insulinMeasure": "DELIVERED", "bolusInitiation": "UNKNOWN", "provider": "CARELINK_CSV" } ],
  "uncertain": { "readings": 0, "insulin": 0, "carbs": 0 } }
```

- `readings`: CGM values that analytics may count, chronological. `meterReadings`: fingerstick values, listed
  separately and never part of CGM coverage or time in range.
- `dataFrom` / `dataTo`: earliest and latest stored reading of any source, possibly outside the window (lets a client
  show an older import instead of an empty "now" window).
- A treatment amount that is not counted (it disagrees with another source at the same moment) is `null`;
  `uncertain` counts such facts.
- No statistics are computed here.

## GET /api/v1/glucose/analytics

Deterministic analytics of the user's stored CGM data, computed on request (`docs/GLUCOSE_INTELLIGENCE_PHASE5.md`).
`Cache-Control: no-store`. All numbers are unrounded; glucose in mg/dL, percentages 0-100, `*Pp` fields in
percentage points. A value that cannot be computed honestly is `null`, never `0`.

Query:

| Parameter | Required | Meaning |
| --- | --- | --- |
| `timeZone` | yes | IANA region id (for example `Asia/Riyadh`). Fixed offsets are rejected. |
| `days` | no | `7`, `14` (default) or `30`. Not combined with `startDate`. |
| `endDate` | no | Last local date (`yyyy-MM-dd`, inclusive) for a preset. Default: the local date of the selected data's newest reading, never after today. |
| `startDate` + `endDate` | no | Explicit local dates, inclusive, 1-31 days, `startDate` not after today. |
| `source` | no | `AUTO` (default), `NIGHTSCOUT` or `CARELINK_CSV`. |

Errors (`400`, `errors[0] = {field: "glucose", message: <code>}`): `INVALID_TIME_ZONE`, `INVALID_PRESET`,
`INVALID_RANGE`, `INVALID_SOURCE`.

```json
{ "methodologyVersion": "glucose-analytics-1", "computedAt": "...",
  "period": { "startDate": "2026-11-03", "endDate": "2026-11-16", "days": 14, "timeZone": "Asia/Riyadh",
              "from": "...", "to": "...", "measureEnd": "...", "partial": false, "anchor": "LATEST_DATA" },
  "source": { "mode": "AUTO", "provider": "CARELINK_CSV", "sourceId": "...", "kind": "IMPORT", "live": false,
              "coverageTo": "...", "lastSuccessAt": "...", "reason": "MULTIPLE_SOURCES_NOT_COMBINED",
              "excluded": [ { "provider": "NIGHTSCOUT", "sourceId": "...", "cgmReadings": 900,
                              "firstReadingAt": "...", "lastReadingAt": "...", "readingsInSelectedGaps": 0,
                              "readingsAfterSelectedEnd": 48 } ] },
  "sufficiency": { "status": "REPRESENTATIVE", "reasons": [], "observedDays": 14.0, "coveragePercent": 97.1,
                   "requiredDays": 14, "requiredCoveragePercent": 70.0 },
  "metrics": { "readings": 3915, "firstReadingAt": "...", "lastReadingAt": "...", "meanMgDl": 150.2,
               "sdMgDl": 48.9, "cvPercent": 32.6, "gmiPercent": 6.9, "gmiSuppressedReason": null,
               "minMgDl": 52.0, "maxMgDl": 320.0, "tirPercent": 68.0, "tbrPercent": 1.2, "tarPercent": 30.8,
               "tirTimePercent": 68.1, "tbrTimePercent": 1.2, "tarTimePercent": 30.7,
               "ranges": [ { "band": "VERY_LOW", "lowerMgDl": null, "lowerInclusive": false, "upperMgDl": 54.0,
                             "upperInclusive": false, "readings": 10, "samplePercent": 0.26, "minutes": 50.0,
                             "timePercent": 0.26 } ],
               "cadence": { "seconds": 300, "measured": true, "regular": true },
               "coverage": { "expectedSlots": 4032, "filledSlots": 3915, "percent": 97.1, "gapMinutes": 540.0,
                             "gapCount": 3, "gaps": [ { "from": "...", "to": "...", "minutes": 180.0 } ] } },
  "days":  [ { "date": "2026-11-03", "from": "...", "to": "...", "status": "COMPLETE", "readings": 288,
               "meanMgDl": 151.0, "sdMgDl": 45.0, "cvPercent": 29.8, "minMgDl": 70.0, "maxMgDl": 260.0,
               "tirPercent": 70.1, "tbrPercent": 0.0, "tarPercent": 29.9, "veryLowPercent": 0.0,
               "veryHighPercent": 2.1, "coveragePercent": 100.0 } ],
  "hours": [ { "hour": 0, "readings": 168, "meanMgDl": 140.0, "p25MgDl": 110.0, "medianMgDl": 138.0,
               "p75MgDl": 165.0, "tirPercent": 80.0, "tbrPercent": 1.0, "tarPercent": 19.0 } ],
  "patterns": { "status": "DETECTED", "blocks": 8, "blocksWithEvidence": 8, "lowEpisodes": 4, "highEpisodes": 20,
                "rules": { "lowBelowMgDl": 70.0, "highAboveMgDl": 250.0, "minEpisodeMinutes": 15.0,
                           "mergeWithinMinutes": 15.0, "blockHours": 3, "blockMinCoveragePercent": 70.0,
                           "minEligibleDays": 5, "minAffectedDays": 3, "minAffectedShare": 0.25 },
                "findings": [ { "kind": "HIGH", "thresholdMgDl": 250.0, "blockStartHour": 21, "blockEndHour": 24,
                                "eligibleDays": 13, "affectedDays": 5, "affectedShare": 0.38, "episodes": 6,
                                "medianEpisodeMinutes": 40.0, "affectedDates": ["2026-11-04"],
                                "episodeOnsets": ["2026-11-04T21:35:00"] } ] },
  "comparison": { "status": "COMPARED", "previousStartDate": "...", "previousEndDate": "...",
                  "current": { "readings": 3915, "coveragePercent": 97.1, "sufficiency": "REPRESENTATIVE" },
                  "previous": { "readings": 3800, "coveragePercent": 94.2, "sufficiency": "REPRESENTATIVE" },
                  "deltas": { "meanMgDl": -3.1, "sdMgDl": 0.4, "cvPp": 0.9, "gmiPp": -0.07, "tirPp": 2.5,
                              "tbrPp": -0.2, "tarPp": -2.3, "veryLowPp": 0.0, "veryHighPp": -0.8 } },
  "treatments": { "insulinComplete": false,
                  "sources": [ { "provider": "CARELINK_CSV", "sourceId": "...",
                                 "totals": { "deliveredBoluses": 40, "deliveredBolusUnits": 120.4, "carbEntries": 38,
                                             "carbGrams": 1200.0, "otherInsulinRecords": 0, "excludedRecords": 0 } } ],
                  "combined": { "deliveredBoluses": 40, "deliveredBolusUnits": 120.4, "carbEntries": 38,
                                "carbGrams": 1200.0, "otherInsulinRecords": 0, "excludedRecords": 0 },
                  "combinedUnavailableReason": null },
  "meter": { "readings": 3 },
  "methodology": { "statistics": "SAMPLE_COUNT", "ranges": "SAMPLE_COUNT", "coverage": "CADENCE_SLOTS",
                   "gapRule": "LONGER_THAN_MAX_15MIN_3CADENCES",
                   "references": ["doi:10.2337/dci19-0028", "doi:10.2337/dc18-1581"] } }
```

(Example values are synthetic; `comparison.current` / `previous` also carry mean, SD, CV, GMI and range shares.)

- Only countable CGM readings of ONE source are used. In `AUTO` mode with several sources, the one with the most
  readings in the period is used; the others are listed in `source.excluded` and `reason` is
  `MULTIPLE_SOURCES_NOT_COMBINED`. Sources are never added together. Meter readings are only counted (`meter`).
- Each `excluded` entry states what the unused source holds: its span, `readingsInSelectedGaps` (inside the selected
  source's gaps) and `readingsAfterSelectedEnd` (after the selected source's `measureEnd`), so a client can say that
  data exists elsewhere and offer `source=` to see it.
- `kind: IMPORT` sources are never `live`. `live` is `true` only for a sync source that succeeded in the last 30 min.
- `measureEnd`: end of the observable time (period end, now, or the source's observed-through time, whichever is
  earliest). Coverage never counts time after it; `partial` is `true` when it is before `to`.
- `gmiPercent` is `null` unless `sufficiency.status = REPRESENTATIVE` (at least 14 days and 70 % coverage). GMI is an
  estimate from mean glucose, not a laboratory HbA1c.
- `patterns.status`: `DETECTED`, `NONE_DETECTED` (every block had enough eligible days) or `INSUFFICIENT_EVIDENCE`.
  Patterns describe past data; they are not predictions.
- `comparison.status`: `COMPARED`, `COMPARED_WITH_LIMITATIONS`, `NO_PRIOR_DATA` or `NO_CURRENT_DATA`; `deltas` is
  `null` unless compared.
- `treatments`: bolus and carbohydrate context per source. `insulinComplete` is always `false` (no basal): bolus units
  are never a total daily dose. `combined` is `null` with `CROSS_SOURCE_TREATMENTS_UNVERIFIED` for several sources,
  or with `NO_TREATMENTS`.
- Future changes to this response are additive; `methodologyVersion` changes when a definition changes.

## GET /api/v1/glucose/analytics/compare

Two periods of the SAME length (7, 14 or 30 local calendar days) of ONE logical CGM source (provider AND source id),
computed with the Phase 5 methodology. Differences are always **A minus B**. Rationale and rules:
`docs/GLUCOSE_INTELLIGENCE_PHASE7.md` §3.

| Parameter | Required | Meaning |
| --- | --- | --- |
| `timeZone` | yes | IANA region id (fixed offsets rejected) |
| `days` | no | `7` (default), `14` or `30` |
| `aStartDate`, `bStartDate` | together | `yyyy-MM-dd`. Both absent: **automatic** (A = the newest period, anchored at the selected data's last day as in `/analytics`; B = the equal period immediately before A). Both present: **custom**; each period is `[start, start + days − 1]`, any order, need not be adjacent |
| `source` | no | `AUTO` (default), `NIGHTSCOUT`, `CARELINK_CSV` |
| `sourceId` | no | one exact source of `source` (from `/sources`); not allowed with `AUTO` |

Rejected before any read (`400`, `errors[0].field = "glucose"`): `INVALID_TIME_ZONE`, `INVALID_PRESET`,
`INVALID_RANGE` (one start only, or a malformed date), `PERIODS_OVERLAP`, `PERIOD_IN_FUTURE` (a period would end after
today in `timeZone`), `PERIOD_TOO_OLD` (a start more than 1095 days ago), `INVALID_SOURCE`. Never swapped or
adjusted silently.

Response `data` (abridged, synthetic):

```json
{ "methodologyVersion": "glucose-analytics-1", "mode": "AUTOMATIC", "days": 7, "timeZone": "Asia/Riyadh",
  "status": "COMPARED_WITH_LIMITATIONS",
  "source": { "mode": "AUTO", "requestedSourceId": null, "provider": "CARELINK_CSV", "sourceId": "…",
              "kind": "IMPORT", "reason": "SINGLE_COMMON_SOURCE" },
  "candidates": [ { "provider": "CARELINK_CSV", "sourceId": "…", "kind": "IMPORT", "readingsA": 2016,
                    "readingsB": 2010, "coverageA": 100.0, "coverageB": 99.7, "common": true, "selected": true } ],
  "a": { "label": "A", "period": { "startDate": "2026-11-23", "endDate": "2026-11-29", "days": 7, "from": "…",
                                   "to": "…", "measureEnd": "…", "partial": false, "anchor": "LATEST_DATA" },
         "sufficiency": { "status": "DESCRIPTIVE", "reasons": ["PERIOD_TOO_SHORT"], "observedDays": 7.0, "…": "…" },
         "metrics": { "…": "same shape as /analytics metrics" },
         "dayCounts": { "requested": 7, "withReadings": 7, "withoutReadings": 0, "notObserved": 0, "partial": 0 },
         "requestedCoveragePercent": 100.0, "patterns": { "…": "same shape as /analytics patterns" },
         "meterReadings": 7 },
  "b": { "label": "B", "period": { "anchor": "PRECEDING", "…": "…" }, "…": "…" },
  "deltas": { "meanMgDl": -6.2, "sdMgDl": -1.0, "cvPp": -0.4, "gmiPp": null, "tirPp": 8.0, "tbrPp": 0.3,
              "tarPp": -8.3, "veryLowPp": 0.1, "veryHighPp": -2.0 },
  "notes": [ { "code": "TIR_ROSE", "period": null, "a": 68.0, "b": 60.0, "difference": 8.0 },
             { "code": "TBR_ROSE", "period": null, "a": 1.5, "b": 1.2, "difference": 0.3 },
             { "code": "NOT_REPRESENTATIVE", "period": null, "a": null, "b": null, "difference": null } ],
  "patternChanges": [ { "kind": "LOW", "thresholdMgDl": 70.0, "blockStartHour": 0, "blockEndHour": 3,
                        "a": { "status": "DETECTED", "eligibleDays": 6, "affectedDays": 4, "affectedShare": 0.67 },
                        "b": { "status": "INSUFFICIENT_EVIDENCE", "eligibleDays": 2, "affectedDays": null,
                               "affectedShare": null } } ],
  "rules": { "similarTirPp": 1.0, "lowsChangePp": 0.1, "coverageDifferencePp": 20.0, "observedDaysDifference": 1.0,
             "lowCoveragePercent": 70.0 } }
```

- `status`: `COMPARED` (both periods representative, no limitation note), `COMPARED_WITH_LIMITATIONS`, or
  `NO_COMMON_SOURCE` (no single source has CGM readings in both periods; `a`/`b` then carry only their periods,
  `deltas` is `null`, `notes` and `patternChanges` are empty).
- `source.reason`: `SINGLE_COMMON_SOURCE`, `BEST_COMMON_SOURCE` (several sources had data in both periods: the one
  whose WEAKER period has the highest coverage wins, then the most readings in that weaker period, then provider
  order NIGHTSCOUT before CARELINK_CSV, then source id), `REQUESTED`, `NO_COMMON_SOURCE`,
  `REQUESTED_SOURCE_INCOMPLETE` (an explicitly requested source lacks readings in a period; no other source is used
  instead). `candidates` lists every source with readings in either period. Sources are never spliced or summed.
- `deltas.gmiPp` only when both periods are representative (≥ 14 observed days and ≥ 70 % coverage). TIR, mean, SD,
  CV and the range shares are always compared when both periods have readings (a week is descriptive, not hidden).
- `notes` codes: changes `TIR_ROSE`/`TIR_FELL`/`TIR_SIMILAR` (|Δ| < 1 pp), `TBR_ROSE`/`TBR_FELL` and `VERY_LOW_ROSE`
  (compared at one display decimal, so a small rise in lows is never hidden); limitations `NOT_REPRESENTATIVE`,
  `LOW_COVERAGE`, `FEWER_DAYS_OBSERVED` (spans differ by ≥ 1 day), `COVERAGE_DIFFERS` (≥ 20 pp), `PARTIAL_PERIOD`,
  `IRREGULAR_CADENCE`; `period` = `A`, `B` or `null` (both).
- `patternChanges` evidence `status`: `DETECTED`, `NOT_DETECTED` (enough eligible days, no recurrence) or
  `INSUFFICIENT_EVIDENCE` (never reported as "absent").
- Reads: at most one bounded reading query per source and period; never the time between distant periods. No
  treatment totals in this response (use `/analytics` for treatment context). `Cache-Control: no-store`.

## POST /api/v1/glucose/imports/carelink-csv

`multipart/form-data`, synchronous (a 30-day export takes seconds; clients should allow up to 5 minutes).

| Part | Required | Meaning |
| --- | --- | --- |
| `file` | yes | The CareLink Personal CSV export. Name must end in `.csv`; content type `text/csv`, `text/plain`, `application/csv`, `text/comma-separated-values`, `application/vnd.ms-excel` or `application/octet-stream`. At most 5 MiB (`REPOCARE_GLUCOSE_CARELINK_CSV_MAX_FILE_BYTES`). The Flutter app sends a fixed name, `carelink-export.csv`. |
| `timeZone` | yes | IANA region zone the user confirmed for the export's local times, e.g. `Asia/Riyadh`. Fixed offsets, `UTC` and `Etc/*` are refused. |
| `confirmTimeZoneChange` | no | `true` after the user confirmed a zone different from earlier imports of the same pump. |

The file is processed in memory and never stored; its name is used only for the extension check and never logged.

Response (`200`, `Cache-Control: no-store`):

```json
{ "result": "SUCCEEDED", "timeZone": "Asia/Riyadh", "importedAt": "...",
  "observedFrom": "...", "observedTo": "...",
  "sources": [ { "provider": "CARELINK_CSV", "sourceId": "d0f3…", "deviceModel": "MiniMed 780G MMT-1886" } ],
  "totals": { "accepted": 8640, "updated": 0, "duplicate": 0, "rejected": 0, "unsupported": 120,
              "uncertain": 0, "failed": 0 },
  "records": { "CGM":     { "received": 8640, "accepted": 8640, "updated": 0, "duplicate": 0, "conflicting": 0,
                            "rejected": 0, "failed": 0, "rejectionReasons": {} },
               "METER":   { }, "INSULIN": { }, "CARBS": { } },
  "rows": { "total": 9000, "imported": 8800, "linked": 90,
            "unsupported": { "BASAL": 30, "ALERT": 30, "AGGREGATED_DAILY_INSULIN": 30 },
            "uncertain": {}, "rejected": {} },
  "warnings": { "INSULIN_TOTALS_INCOMPLETE": 1 },
  "insulinComplete": false }
```

- `result`: `SUCCEEDED`, or `ALREADY_IMPORTED` (nothing new; every record was a duplicate).
- `observedFrom` / `observedTo`: span of the CGM readings in the file.
- `totals.rejected`: unreadable rows plus records the validation refused. `unsupported`: rows of kinds RepoCare does
  not import. `uncertain`: rows held back because their meaning is unclear, plus records conflicting with an earlier
  import of the same moment.
- `rows`: every data row lands in exactly one bucket (`imported`, `linked` = bolus start rows joined to their
  delivery, `unsupported`, `uncertain`, `rejected`).
- `insulinComplete` is always `false`: basal and automatic insulin appear in the export only as daily totals.
- Row categories: unsupported `CALIBRATION_ENTRY`, `CANCELLED_BOLUS`, `NON_NORMAL_BOLUS`, `ZERO_DELIVERY`,
  `BOLUS_WIZARD_ESTIMATE`, `BASAL`, `PRIME_OR_FILL`, `SUSPEND_OR_REWIND`, `ALERT`, `SENSOR_STATUS`, `EVENT_MARKER`,
  `DEVICE_STATUS`, `SETTINGS`, `AGGREGATED_DAILY_INSULIN`, `UNKNOWN_SECTION`, `EMPTY_ROW`, `OTHER_EVENT`; uncertain
  `CARBS_WITHOUT_DELIVERED_BOLUS`, `BOLUS_START_BEFORE_EXPORT`, `BOLUS_DELIVERY_AFTER_EXPORT`,
  `BOLUS_DELIVERY_NOT_CONFIRMED`; rejected `MALFORMED_ROW`, `MALFORMED_TIMESTAMP`, `MALFORMED_NUMBER`.
- Warnings: `INSULIN_TOTALS_INCOMPLETE`, `UNKNOWN_COLUMNS_IGNORED`, `UNKNOWN_SECTION_IGNORED`,
  `AMBIGUOUS_LOCAL_TIME`, `BOLUS_TIME_FROM_COMPLETION`, `AMBIGUOUS_BOLUS_LINK` (values are counts).

Partial failure (some records could not be saved): `503`, `success: false`, `errors[0].message = STORAGE_FAILURE`,
with the same body in `data` (`result: PARTIAL_FAILURE`, `totals.failed > 0`). Re-sending the same file is safe and
only fills in what is missing.

| Code | Status | Meaning |
| --- | --- | --- |
| `MISSING_FILE` | 422 | No `file` part |
| `UNSUPPORTED_FILE_TYPE` | 415 | Not `.csv`, wrong content type, or an archive/PDF/spreadsheet by its bytes |
| `FILE_TOO_LARGE` | 413 | Over the limit (also from the multipart limit) |
| `EMPTY_FILE` | 422 | No content |
| `INVALID_ENCODING` | 422 | Not strict UTF-8 text (a byte order mark is allowed) |
| `MALFORMED_CSV` | 422 (400 for an unreadable multipart body) | Not valid CSV (e.g. unterminated quote) |
| `NOT_A_CARELINK_EXPORT` | 422 | No device marker + `Index,Date,Time` header layout |
| `MISSING_REQUIRED_COLUMN` | 422 | A header without `Sensor Glucose (mg/dL)` |
| `DUPLICATE_COLUMN` | 422 | A column name twice in one header |
| `UNSUPPORTED_UNIT` | 422 | Any `(mmol/L)` column |
| `MISSING_DEVICE_IDENTITY` | 422 | A device marker without a serial number |
| `UNSUPPORTED_DATE_FORMAT` | 422 | No row has a `yyyy/MM/dd` (or `yyyy-MM-dd`) date with `HH:mm:ss` time |
| `DEVICE_CLOCK_CHANGED` | 422 | A `New Device Time` entry (pump clock changed during the export) |
| `TOO_MANY_ROWS` / `TOO_MANY_COLUMNS` / `FIELD_TOO_LONG` | 422 | Over the processing limits |
| `SPAN_TOO_LONG` | 422 | Rows span more than 92 days |
| `NO_SUPPORTED_DATA` | 422 | No CGM, meter, carbohydrate or delivered-bolus record |
| `MISSING_TIMEZONE` / `INVALID_TIMEZONE` | 422 | `timeZone` missing or not a region zone |
| `TIMEZONE_MISMATCH` | 409 | Earlier imports of this pump used another zone; `errors[1] = {field: previousTimeZone, message: <zone>}`. Re-send with `confirmTimeZoneChange=true` after the user confirms. |
| `IMPORT_IN_PROGRESS` | 409 | Another import of this user is running |
| `STORAGE_FAILURE` | 503 | Storage unavailable before or during the import; retry |

# Security Rules

- `glucoseReadings`, `glucoseTreatments`, `glucoseSources` are backend-only (Admin SDK); clients have no access.
- No file, file name, file hash, row, health value, serial number or patient detail is logged or stored as text.
- No external service is contacted by the import, the reads or the analytics.
- Analytics and comparisons are computed on request and never stored; the services log no uid, health value, zone
  or date. (The shared request-log line records method, path and status, with the authenticated uid in its log
  context; glucose paths carry no health values.)
