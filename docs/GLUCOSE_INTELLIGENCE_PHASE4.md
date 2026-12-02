# Glucose Intelligence — Phase 4: CareLink CSV Import

Status: implemented on `feature/glucose-intelligence`. Phase 5 (PDF report comparison) has not started.

## Validation status

| Validation | State |
| --- | --- |
| Automated backend tests (parser, mapper, import service, history, HTTP boundary, feature flag) | **Completed** — all new tests pass (§10) |
| Full backend suite | **Completed with pre-existing failures** — 20 AI-chat tests fail identically on the unmodified Phase 3 commit (§10.1) |
| Local Firestore emulator, synthetic 30-day export (import, re-import, history, parallel Nightscout ingestion) | **Completed** — 2/2 pass (§10.2) |
| Owner's real CareLink export, LOCAL emulator only, data deleted afterwards | **Completed** 2026-12-02 — passed (§10.3); counts only in the private handover |
| Flutter static analysis and widget/unit tests | **Completed** — no issues, all pass (§10.4) |
| Real-world cross-source deduplication (overlapping Nightscout and CareLink data of the same days) | **Pending** — no overlapping real data was available; must be validated before combined treatment analytics are approved in Phase 5 (§11) |
| Production Firestore, Render deployment, physical phone | **Pending** — nothing deployed; only tests and the local emulator were used |

## In one paragraph (for the defense)

A user without a Nightscout account exports their pump and sensor history from Medtronic CareLink Personal as a CSV
file and imports it in Glucose Insights. They confirm the time zone their pump clock was set to, because the file
only contains local times. The backend reads the file with a real CSV parser, checks that it is a genuine CareLink
export, and turns it into the same canonical records Nightscout data uses: sensor glucose, fingerstick meter values
(kept separate), carbohydrate entries and delivered boluses only. Everything else (basal, alerts, estimates, daily
totals) is counted but not imported, and insulin totals are marked incomplete. Importing the same or an overlapping
file again never duplicates anything; a failed import can simply be repeated. The file is never stored. Glucose
Insights then shows one chart for all sources, with the observation dates, the source and the last import, and never
calls imported data "live".

## Scope

Built: CareLink CSV parser and mapper, synchronous import endpoint, source-aware read endpoints
(`/glucose/sources`, `/glucose/history`), the CGM/meter separation in cross-source reconciliation, the Flutter import
flow, export guide and the shared source-aware history.

Not built: PDF report comparison (Phase 5), Dexcom, any manufacturer credentials or API, LLM/AI/RAG changes,
analytics, treatment advice.

## 1. Architecture

```text
Flutter import screen ──multipart──▶ CareLinkCsvController (feature flag, file checks, uid from the token)
                                        │
                                        ▼
                              CareLinkCsvImportService
     CareLinkCsvParser (structure) ─▶ CareLinkCsvMapper (meaning) ─▶ GlucoseIngestionService (Phase 2)
                                                                       │ normalize, bucket merge, run summary
                                                                       ▼
                                   glucoseReadings / glucoseTreatments / glucoseSources (provider CARELINK_CSV)
Flutter Glucose Insights ◀── GlucoseHistoryController ◀── GlucoseHistoryService ◀── CrossSourceReconciler (read time)
```

The Phase 2 foundation is reused unchanged: same raw records, normalizers, keys, buckets, repositories and run
summaries. There is no second raw store and no Nightscout code path is involved: the import has its own source and no
checkpoint (`advance = null`), so Nightscout sources and checkpoints are never read or written by it.

## 2. The CareLink Personal CSV format (verified on a real export, structure only)

- UTF-8 with a byte order mark, CRLF line ends, standard CSV quoting.
- A patient preamble (names, export range, device list). RepoCare ignores it completely and never stores or logs it.
- Sections, each introduced by a marker row `-------,<model>,<role>,<serial>,<label>` and a header row starting
  `Index,Date,Time`. The real export had three sections with identical 54-column headers: pump events (`Pump`, label
  `-------`), a daily automatic-insulin summary (`Pump`, label `Aggregated Auto Insulin Data`) and sensor events
  (`Sensor`, label `-------`), all with the same pump serial.
- Dates `yyyy/MM/dd`, times `HH:mm:ss`, decimal points, rows newest first.
- A bolus appears as a programming row (selected amount, Bolus Number) and, seconds to minutes later, a completion row
  with the same Bolus Number and the delivered amount. Bolus Wizard rows (carbohydrates, status) share the
  programming row's second. Bolus Numbers wrap and are reused.
- Meter values appear twice: `BG Reading` and `Sensor Calibration BG`.

## 3. Parsing rules (`CareLinkCsvParser`)

- Real CSV library: `jackson-dataformat-csv` (same Jackson family and version Spring Boot already manages), no manual
  comma splitting. Every cell stays text; formula-looking text (`=…`, `@…`) is never evaluated.
- Refused before parsing: empty files, files over the size limit, archives/PDF/legacy and OOXML spreadsheets/gzip/RAR/
  7z by their signatures, anything that is not strict UTF-8, NUL characters.
- Columns are read by name, per header; repeated headers re-map columns; reordered and additional columns work.
  Unknown column names are counted (`UNKNOWN_COLUMNS_IGNORED`) and never guessed.
- Whole-file rejections: duplicated column name, missing `Sensor Glucose (mg/dL)`, any `(mmol/L)` column, a header
  without a device marker, a marker without a header, a marker without a serial number, malformed CSV.
- A data row whose width differs from its header is counted (`MALFORMED_ROW`) and skipped.
- Limits (configurable): 5 MiB, 60,000 records, 100 columns, 512 characters per value, 92 days of rows.

## 4. Mapping rules (`CareLinkCsvMapper`)

Every data row ends in exactly one bucket: imported, linked, unsupported, uncertain or rejected.

| Source | Becomes | Notes |
| --- | --- | --- |
| `Sensor Glucose (mg/dL)` | CGM reading | provenance "Sensor glucose", device model only |
| `BG Reading (mg/dL)` | METER reading | never CGM; never paired with CGM across sources; not in CGM coverage or time in range |
| `Sensor Calibration BG (mg/dL)` | unsupported `CALIBRATION_ENTRY` | repeats the meter value |
| `BWZ Carb Input (grams)` > 0 with `BWZ Status = Delivered` | CARBOHYDRATE at the wizard row's time | a logged entry; other statuses: uncertain `CARBS_WITHOUT_DELIVERED_BOLUS`; 0 g: unsupported |
| `Bolus Volume Delivered (U)` > 0, `Bolus Type = Normal` | BOLUS, `DELIVERED`, programmed = selected amount on the same row | initiation `UNKNOWN`; evidence `carelink.csv.bolusType`, `.bolusSource`, `.timeBasis` |
| Square/Dual boluses, zero deliveries, cancellations | unsupported | |
| Programming row linked one-to-one to a completion | `linked` | gives the bolus its start time |
| Programming row without a delivery | uncertain | never turned into insulin |
| Wizard estimates, basal, temp basal, prime/fill, suspend/rewind, alerts, sensor status, markers, settings | unsupported by category | |
| `Aggregated Auto Insulin Data` section | unsupported `AGGREGATED_DAILY_INSULIN` | daily totals, not deliveries |

Bolus time: the start time when exactly one programming row with the same Bolus Number lies 0–30 min before the
completion (and that programming row is claimed by no other completion); otherwise the completion time, recorded as
`timeBasis=DELIVERY_COMPLETED`. A completion within 30 min of the section's first row without a start is held back
(`BOLUS_START_BEFORE_EXPORT`): the start may be in the previous export, and storing it at a different time would
create a second key for the same bolus when the overlapping export is imported. Programming rows within 30 min of the
section's end without a completion are uncertain (`BOLUS_DELIVERY_AFTER_EXPORT`).

Insulin totals from a CSV are always reported as incomplete (`insulinComplete: false`): automatic micro-boluses and
basal appear only as daily totals. No value is ever inferred and no advice is produced.

## 5. Time zone and clock

- The CSV contains local times only. The user must choose and explicitly confirm an IANA region zone; fixed offsets,
  `UTC` and `Etc/*` are refused. The app suggests the zone of the previous import, else `Asia/Riyadh` when the phone
  is at UTC+3, else nothing; the suggestion still needs the confirmation checkbox.
- Conversion uses the Phase 2 `TimestampNormalizer`: a local time skipped by daylight saving is rejected
  (`NONEXISTENT_LOCAL_TIME`), a repeated one uses the earlier offset and is flagged (`AMBIGUOUS_LOCAL_TIME`, also a
  warning in the summary).
- A `New Device Time` entry means the pump clock changed inside the export; one zone cannot describe both clocks, so
  the file is refused (`DEVICE_CLOCK_CHANGED`).
- A later import of the same pump in a different zone is refused (`409 TIMEZONE_MISMATCH`, with the earlier zone)
  until the user confirms the change. The earlier zone is read from the newest stored record's `originalTimeZone`.

## 6. Identity and repeated imports

- Source: `CARELINK_CSV` + `d` + 24 hex characters of SHA-256(`repocare-carelink-csv-device|v1|uid|serial`): one
  stable logical source per user and pump across all exports, not reversible without the uid and serial. Neither the
  serial, the file name, a file hash nor the CSV `Index` column is identity. Several devices in one file become several
  sources.
- Records have no source ids, so Phase 2 fingerprints apply: glucose by time and measurement type (a changed value at
  the same moment is a `REVISION_CONFLICT`, kept but not counted, reported as uncertain); treatments by time, type,
  label, amounts and an ordinal among identical events in the same import, so repeated identical events keep stable
  ordinals across overlapping exports.
- Re-importing the same file: `ALREADY_IMPORTED`, every record `DUPLICATE`, no write. An overlapping later export adds
  only the new days. Two identical treatments in the same second are both stored; by the Phase 2 rule only one counts
  (`POSSIBLE_DUPLICATE`) because a CSV gives nothing that proves them distinct.
- Partial failure: buckets are merged one transaction at a time; a failed bucket leaves the others stored, the
  response is `503 STORAGE_FAILURE` with the counts, and re-sending the file fills in only what is missing.
- Concurrency: one import per user at a time in a process (`409 IMPORT_IN_PROGRESS`); merges are idempotent and
  transactional anyway. A Nightscout sync writes to a different source's documents, so both can run at once (tested on
  the emulator).

## 7. Reading and reconciliation

`GET /glucose/history` reads every source of the user that overlaps the window, then reconciles at read time with the
Phase 2 `CrossSourceReconciler`: equal values within 60 s / 1 mg/dL (insulin 0.05 U, carbs 0.5 g) count once, in the
preferred source (Nightscout first); disagreeing values are counted by neither and reported as uncertain. Phase 4 fix:
glucose readings now pair only with the same measurement type, so a meter value is never paired with, or hidden by,
a CGM value.

## 8. Security and privacy

- Authenticated route; the uid comes only from the Firebase principal. Collections stay backend-only (no client
  access; the project keeps no client rules file in the repository, deployment instructions in §12).
- The file is read into memory (bounded) and dropped; the servlet's temporary part is deleted by Spring at the end of
  the request. Nothing is written to disk by RepoCare.
- Logged: counts, result and elapsed time only. Never: file name, rows, values, serial numbers, patient preamble.
  Exception messages contain only fixed texts. The Flutter app sends a fixed file name (`carelink-export.csv`) because
  real export names contain the patient's name.
- Responses contain the device model and a pseudonymous source id, never the serial.
- No external service is contacted.

## 9. Flutter

- Glucose Insights without a Nightscout connection offers two ways to add data: **Import CareLink CSV** (with "How to
  export your glucose data?") and **Connect Nightscout**. Stored data (an import, or Nightscout data kept after a
  disconnect) appears in the shared history above the options. If Nightscout is disabled on the backend, only the
  import is offered.
- One shared, source-aware history section (`GlucoseHistorySection`) replaces the Nightscout-only history card in the
  connected view as well: sources with observation span, last import or last successful sync, and the import time
  zone; "Imported · not live" for imports; the chart with 3/6/12/24 h windows, earlier/later stepping, the window's
  dates, the sources in the window, a note on meter readings and on uncertain values. When the newest data is older
  than the window (an import), the window ends at the data instead of showing an empty "now".
- Import screen: file picker (`.csv`, ≤ 5 MB checked locally), time-zone dropdown with confirmation checkbox,
  upload progress then processing, error messages for every contract code, a time-zone-change confirmation dialog,
  and a summary (new, updated, already imported, not imported, uncertain, rejected, not saved, observed span, zone,
  insulin incomplete). A partial failure is shown as a warning with **Try again**; it is never shown as success.
- Export guide: four bilingual steps starting at `https://www.medtronic-diabetes.com/en-MENA/carelink`. Each step has a
  screenshot slot that stays empty until a verified screenshot is added; no screenshots were invented. Dexcom is not
  mentioned.
- English and Arabic strings; generated with Flutter 3.44.4.

## 10. Tests executed

All with synthetic data except §10.3. Nothing touched production Firebase, Render or a phone.

### 10.1 Backend unit and HTTP tests

| Suite | Result |
| --- | --- |
| `CareLinkCsvParserTests` (BOM, CRLF/LF, quotes with commas/quotes/line breaks, reordered/extra/repeated headers, multiple devices, malformed rows, unknown sections, header and layout errors, binary/encoding refusals, formulas, limits) | 13/13 |
| `CareLinkCsvMapperTests` (CGM vs meter, calibration, linked bolus start, delivered-only insulin, selected/estimates/basal/prime/aggregates never insulin, square/zero, ambiguous links, export-edge holds, carbohydrate statuses, malformed values, date formats, clock change, span, no data, multi-device accounting, empty rows, DST overlap) | 13/13 |
| `CareLinkCsvImportServiceTests` (30-day import, pseudonymous source without checkpoint, no serial or preamble in logs, re-import, overlapping exports, edited values, same-second identical entries, user isolation, Nightscout untouched, partial failure and retry, time-zone validation/mismatch/confirmation, skipped DST time, concurrent import guard, nothing stored on refusal) | 13/13 |
| `CareLinkCsvHttpBoundaryTests` (auth on all routes, uid from token, file name not logged, confirmation flag, file checks, multipart limit, error codes with earlier zone, 503 partial failure with counts, history range errors) | 8/8 |
| `CareLinkCsvDisabledByDefaultTests` (no import route/service when off; history present) | 1/1 |
| `GlucoseHistoryServiceTests` (CSV-only user, cross-source counting once, meter separate, isolation, ranges) | 4/4 |
| `CrossSourceReconcilerTests` (+ meter never paired with CGM) | 13/13 |

Full suite (`./mvnw -B clean test`, final run): 6,220 run, 2 skipped, every glucose suite passing. The only 20
failures/errors are AI-chat tests
(`AttachedReportIntentRoutingTests`, `BilingualPersonalRoutingTests`, `GeneralKnowledgeAnswerTests`,
`NaturalReportRoutingTests`, `BoundedResultAnswerTests`, `FollowUpConversationTests`,
`PersonalizedAnswerGenerationTests`, `Q11ChatAnswerTests`) fail identically on the unmodified Phase 3 commit `e9c6a28`
(verified in a clean worktree: 416 run, 10 failures, 10 errors). They are AI-team code and were not changed.
Reproduction on the baseline:

```text
git worktree add --detach <temp-dir> e9c6a28
cd <temp-dir>/backend
./mvnw test -Dtest='AttachedReportIntentRoutingTests,BilingualPersonalRoutingTests,GeneralKnowledgeAnswerTests,NaturalReportRoutingTests,BoundedResultAnswerTests,FollowUpConversationTests,PersonalizedAnswerGenerationTests,Q11ChatAnswerTests'
# -> Tests run: 416, Failures: 10, Errors: 10 (same tests as on this branch)
```

The failures are routing/answer assertions (unexpected provider interactions, `AiProviderException` from the safety
policy) in code Phase 4 does not touch; they are reported to the AI team, not fixed here.

### 10.2 Emulator, synthetic export (`CareLinkCsvEmulatorIT`)

`FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=CareLinkCsvEmulatorIT` — 2/2 pass, all documents deleted
after each test.

| Measurement (30 days: 8,640 CGM, 30 meter, 90 boluses, 90 carbohydrate entries, ~770 KB) | Result |
| --- | --- |
| First import | 6.4 s, `SUCCEEDED`, 8,850 accepted, 0 failed |
| Same file again | 3.4 s, `ALREADY_IMPORTED`, 8,850 duplicates, 0 written |
| History read, 31-day window | 0.6 s, 8,640 CGM, 30 meter, 180 treatments |
| Import and a 7-day Nightscout ingestion of the same user in parallel | both `SUCCEEDED`, complete |

### 10.3 Owner's real export (`CareLinkRealExportIT`, opt-in)

Run once on 2026-12-02 with `CARELINK_REAL_EXPORT` (local path outside the repository), `CARELINK_REAL_TIMEZONE`
and the LOCAL emulator: import `SUCCEEDED` in 4.3 s with 0 failed and 0 rejected records, every data row accounted
for, every delivered bolus linked to its start row, re-import `ALREADY_IMPORTED` in 2.4 s, history readable, then all
emulator documents of the test user deleted (0 remaining). The file was not copied, uploaded or committed; only
aggregate counts were printed. Personal counts are in the private handover only.

Row accounting (holds for every import, asserted by the test): every data row is in exactly one bucket, so
`imported + linked + unsupported + uncertain + rejected = total`. `imported` rows each produced one stored record
(CGM, meter, delivered bolus completion row, or carbohydrate wizard row). `linked` rows are the bolus START rows
(programming rows, selected amount only) joined one-to-one to a completion row: they only give the bolus its start time
and produce no record. On the real export the linked count equals the delivered-bolus count, which is why "imported
records + excluded rows" is lower than the total by exactly that number.

Amount verification (opt-in `CARELINK_REAL_EXPECTED`): a separate Python script (standard `csv` module, not the
backend code, kept outside the repository) computed from the file the number and total of delivered Normal boluses
(`Bolus Volume Delivered (U)` on event-section completion rows), the total of the amounts selected on those same rows,
and the number and total of carbohydrate entries (`BWZ Carb Input (grams)` > 0 with status `Delivered`). The test
compared them with what was stored: all matched; every bolus is `DELIVERED` with no carbohydrates, every carbohydrate
entry has no insulin, no other treatment type was stored, nothing from the start rows or the daily-aggregate section
was stored as insulin, and every record is countable. Only match results were printed.

### 10.4 Flutter

`flutter analyze`: no issues. `flutter test`: all pass, including new `carelink_import_test.dart` (options, CSV-only
history anchored at the data and labelled not live, history after a Nightscout disconnect, navigation, file and
time-zone gating, summary, repeated import, partial failure and retry, time-zone change dialog, error messages,
Arabic narrow screen with large text, guide steps and link, zone suggestion) and `glucose_data_models_test.dart`.

## 11. Limitations and risks

- **Real-world cross-source deduplication is pending.** Reconciliation between overlapping Nightscout and CareLink
  data is implemented and unit-tested with synthetic data only. CSV boluses use the delivery start; whether
  Nightscout's uploader uses the same instant could not be checked (no overlapping real data). If they differ by more
  than 60 s, the same bolus would be counted once in each source. This must be validated with overlapping real
  Nightscout and CareLink data before combined treatment analytics are approved in Phase 5.
- Only `mg/dL` exports and the MiniMed 7xx column set were verified; other locales/date formats are refused rather
  than guessed.
- A pump clock change refuses the whole export; the user must export around it.
- Square and dual boluses are not imported (counted unsupported).
- Two identical treatments in the same second count once (Phase 2 rule).
- The per-user import guard is per process; with several backend instances two simultaneous imports of one user are
  still safe (idempotent merges) but both run.
- The source pseudonym is not a secret: anyone with the uid and the serial can recompute it (it is stored only in
  backend-only collections).
- Synchronous import: a 30-day export took seconds on the emulator; production latency is unmeasured. The app waits up
  to 5 minutes.

## 12. Deployment instructions for Amir

1. **Environment variables (Render backend):** `REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED=true`. Optional limits:
   `REPOCARE_GLUCOSE_CARELINK_CSV_MAX_FILE_BYTES` (5242880; keep below `REPOCARE_MULTIPART_MAX_FILE_SIZE`, 6MB),
   `..._MAX_RECORDS` (60000), `..._MAX_COLUMNS` (100), `..._MAX_FIELD_CHARS` (512), `..._MAX_SPAN` (92d). No secrets.
2. **Firestore:** no new collection or index. Keep `glucoseReadings`, `glucoseTreatments`, `glucoseSources`
   deny-all for clients.
3. **Proxy/timeouts:** the import request may take up to a minute for large files; make sure the platform's request
   timeout allows it.
4. **Post-deployment verification:** with a test account, import a synthetic or test CSV → `SUCCEEDED`; import it
   again → `ALREADY_IMPORTED`; `GET /api/v1/glucose/sources` lists `CARELINK_CSV` with `kind: IMPORT`; the logs show
   counts only (no file name).
