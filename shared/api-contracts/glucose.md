# Glucose API Contract (sources, history, CareLink CSV import)

## Implementation status

- `GET /api/v1/glucose/sources`, `GET /api/v1/glucose/history`: `IMPLEMENTED` (Glucose Intelligence Phase 4). Always
  registered: they only read the authenticated user's own stored data.
- `POST /api/v1/glucose/imports/carelink-csv`: `IMPLEMENTED` (Phase 4), behind
  `REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED` (default `false`). When off, the route returns `404`.
- Nightscout routes: `shared/api-contracts/nightscout.md` (unchanged).
- PDF report comparison: `NOT IMPLEMENTED` (Phase 5).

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
- No external service is contacted by the import or the reads.
