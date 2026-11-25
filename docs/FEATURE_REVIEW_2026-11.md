# Feature Review Before Code Freeze (November 2026)

Technical and quality review of backend features before the code freeze. Each session reviews a group of features
against `shared/` (the source of truth) and `docs/`. AI Chat was reviewed separately in
`docs/AI_CHAT_QUALITY_CHANGES_2026-11.md` and is not repeated here.

## How to read this file

| Session | Date | Features | Status |
|---------|------|----------|--------|
| 1 | 2026-11-25 | Medical Reports, Report Insights, Health Alerts | Done (review, decisions and fixes) |
| 2 | 2026-11-25 | Health Summary, Trends, Sensors and Devices, Google Health | Review done; decisions pending, nothing fixed yet |
| 3 | — | (next session) | Not started |

Each feature section has the same parts: Summary, Findings, Tests, Known limitations.

**Finding IDs** use a feature prefix: `MR` Medical Reports, `RI` Report Insights, `HA` Health Alerts, `HS` Health
Summary, `TR` Trends, `SD` Sensors and Devices, `GH` Google Health. Later sessions add their own prefixes. IDs are never
reused.

**Severity**

| Severity | Meaning |
|----------|---------|
| High | Wrong health data stored or shown to the user, or a security/privacy hole. |
| Medium | Contract mismatch, or a reliability/concurrency defect with a user-visible effect. |
| Low | Performance, hygiene, validation hardening, or documentation drift. |

**Status**

| Status | Meaning |
|--------|---------|
| Fixed | Changed in the session, with a test (or, for documentation, the documents named). |
| Proposed | Fix described, not applied. Needs a decision or is larger than a freeze fix. |
| Accepted | Known and kept as is, with the reason given. |

File references are `path:line` at the time of the review (from `backend/src/main/java/com/repocare/backend/` unless
the path says otherwise).

---

# Session 1 (2026-11-25): Medical Reports, Report Insights, Health Alerts

Scope: upload, extraction (native PDF and OCR), parsing, normalization, reference ranges, flags, processing lifecycle,
Report Insights and Health Alerts: backend code, tests, `shared/` contracts and `docs/`. `ai/**` and `aichat/**` were not
changed.

Rules for this session: no behaviour change unless it fixes a clear bug or was approved; ownership checks and privacy
kept; logging follows `docs/CODE_CONVENTIONS.md` (see MR-12); `./mvnw clean test` all green.

The session ran in two steps: the review (all findings Proposed except MR-5), then the team lead's decisions, after
which every finding below was fixed or accepted.

### Decisions (team lead, 2026-11-25)

| Finding | Decision |
|---------|----------|
| MR-1 | CBC freeze reopened for input validation only: negative numeric values are rejected for all v1 analytes. Recorded in the `shared/domain/medical-reports.md` Decision Log. |
| RI-1 | A flag from RepoCare's built-in bands (reference source `NONE` with a flag) or a trusted fallback is never described as "printed on your report"; it gets the standard-range wording. `shared/domain/report-insights.md` updated first. |
| HA-1 | `shared/` wins: an invalid alert transition returns 400. |
| MR-12 / HA-6 | Opaque record ids (`reportId`, `alertId`) are allowed in backend WARN logs; names, health values, file content and tokens never are. Stated in `docs/CODE_CONVENTIONS.md`; AI Chat keeps its stricter rule. |
| Others | Fix now: HA-2, HA-3, HA-4, MR-3, MR-4, MR-6, MR-7, MR-8, MR-9 (422), MR-10, MR-11, MR-13, MR-14. |

### Shared contracts and docs changed

| File | Change |
|------|--------|
| `shared/domain/medical-reports.md` | Numeric Value Validation (no negatives); CBC freeze note; Built-in categorical bands (stored shape); processing limits and FAILED examples; stale recovery schedule and `UPLOADING` cleanup; delete leaves no alert; real class names; Decision Log. |
| `shared/domain/report-insights.md` | Flag-to-text mapping by reference source (`NONE` with a flag → standard-range wording); missing-entry rule; decision log. |
| `shared/api-contracts/medical-reports.md` | File signature rule; `reportName` ≤ 100 characters → 422; malformed upload → 400; page/time limits under FAILED; delete and alerts. |
| `shared/dto-specs/Medical-Reports/UploadMedicalReportRequest.md` | File signature rule, 20-page limit (processing), `reportName` limit and 422. |
| `shared/api-contracts/alerts.md`, `shared/dto-specs/Alerts/UpdateAlertStatusRequest.md` | 400 for `DISMISSED` → `READ`, 422 for invalid values; atomic transition; deleted alert → 404. |
| `docs/CODE_CONVENTIONS.md` | Logging privacy rule stated in one sentence; AI Chat's stricter rule. |
| `docs/FIREBASE_STRUCTURE.md` | Reports list projection; recovery queries; new `healthAlerts` reads and writes table; delete cleanup. |
| `docs/ARCHITECTURE.md`, `docs/REPORT_INSIGHTS_V1_DESIGN.md` | Real class names; standard-range wording rule. |
| `backend/src/main/resources/application.yml`, `backend/.env.example` | `stale-recovery-interval`, `max-pdf-pages`, `native-extraction-timeout`, `ocr-request-timeout`. |

### Verification

`./mvnw clean test` (foreground): **5,734 tests, 0 failures, 0 errors, 2 skipped** (`MealAiLiveTest` and
`ChatLiveEvalTest`, live tests that are off by default). Before the session: 5,695.

---

## Medical Reports

### Summary

The upload, ownership, lifecycle and reference/flag logic match `shared/api-contracts/medical-reports.md` and
`shared/domain/medical-reports.md`:

- Every read, file download, retry and delete goes through `findByUidAndReportId`, which checks `uid` before mapping a
  document and hides `UPLOADING`/`DELETED`. Storage paths, raw text and provenance are not in any DTO.
- Upload validation covers file presence, one file, empty file, extension + content type + file signature,
  `reportType`, future date (Riyadh calendar), `reportName` (blank → 400, over 100 characters → 422) and size (413).
- Processing writes are guarded by the attempt number inside Firestore transactions, so a deleted or retried report is
  never recreated or overwritten. Retry is a transaction that accepts only `FAILED`.
- The comparator-aware flag calculator matches every example in the domain table, `valueComparator` is preserved end to
  end, and negative values are now rejected as input.
- Stale `PROCESSING` and `UPLOADING` state is recovered at startup and every 10 minutes; PDFs are limited to 20 pages,
  60 seconds of native extraction and 120 seconds per OCR request.
- Logs carry the report id and fixed categories only; no health data, names, tokens or file content.

Not line-reviewed in this session: the internals of the frozen CBC/LFT/KFT/Lipid/Glucose row extraction and layout
reconstruction (`report/parsing/ReportRowExtractor.java`, `report/extraction/LogicalLabRowReconstructor.java`,
`report/extraction/PdfBoxVisualTextRenderer.java`). They are covered by the regression suites listed under Tests.

### Findings

| ID | Severity | Area | File:line | Finding | Status |
|----|----------|------|-----------|---------|--------|
| MR-1 | High | Correctness | `report/structured/RawNumericValueParser.java:32-44` | A negative result value was accepted: `Hemoglobin : -13.5 g/dL 13.0-17.0` was stored as `-13.5`, `EQ`, flag `LOW`, which also raised an `ABNORMAL_BIOMARKER` alert and a "low hemoglobin" insight. **Fix:** the parser rejects any value below zero (zero stays valid), so the biomarker stays `null` with no flag, no alert and no insight, in every panel. Approved reopening of the CBC freeze for input validation only. Tests: `RawNumericValueParserTests`, `NegativeValueRejectionTests` (the −13.5 case through the real normalizer, detector, parsers and pipeline; LFT/KFT negatives), `MedicalReportProcessingJobTests.negativeHemoglobinIsStoredEmptyWithoutFlagSoItCannotRaiseAnAbnormalAlert`. | Fixed |
| MR-2 | Medium | Correctness / contract | `report/structured/StructuredReportPipeline.java:148-172` | Lipid and glucose results without a valid report range are classified by built-in categorical bands and stored with a flag but `referenceRule = NONE`, `referenceSource = NONE` and no min/max; this was undocumented. **Fix:** the storage shape is documented (`shared/domain/medical-reports.md`, Built-in categorical bands) and consumers must not describe it as the report's range (RI-1). Code unchanged. | Fixed (documented) |
| MR-3 | Medium | Reliability | `report/MedicalReportStaleProcessingRecovery.java` | Stale `PROCESSING` recovery ran only at startup, so a hung attempt stayed `PROCESSING` until a restart. **Fix:** the same recovery runs at startup and then every `stale-recovery-interval` (default 10 minutes) on a daemon scheduler; a failed pass is logged by exception class and never stops the schedule. Safe with several instances: each report is moved by a guarded transaction and only the instance whose transition applied raises the alert. Tests: `MedicalReportStaleProcessingRecoveryTests`. | Fixed |
| MR-4 | Medium | Reliability / performance | `report/extraction/PdfBoxNativePdfTextExtractor.java`, `report/extraction/GoogleDocumentAiOcrConfig.java` | No page or time limit on extraction. **Fix:** a PDF over 20 pages is rejected before any text extraction; native extraction stops after 60 seconds (checked before each page); a Document AI request, including the client's own retries, is capped at 120 seconds (each RPC too). Over a limit → `ExtractionLimitExceededException` → `FAILED` with the usual failure alert, no OCR fallback. All configurable. Tests: `PdfExtractionLimitsTests`. | Fixed |
| MR-5 | Medium | Reliability | `report/MedicalReportProcessingJob.java:196` | The job caught only `RuntimeException`; a `StackOverflowError` from a hostile PDF left the report `PROCESSING`. Now handled like any processing failure. Test: `MedicalReportProcessingJobTests.stackOverflowWhileExtracting…`. | Fixed |
| MR-6 | Medium | Performance | `firebase/repository/FirestoreMedicalReportReadRepository.java:41-56` | The reports list read every full document, including `rawExtractedText` (up to 500,000 bytes each). **Fix:** the list query uses a field projection with every field except `rawExtractedText`; the response is unchanged, and by-id reads (used by processing) still load everything. Tests: `FirestoreBoundedReadTests.listReadProjectsAwayExtractedTextButKeepsEveryOtherField`, `FirestoreReadRepositorySortingTests`. | Fixed |
| MR-7 | Medium | Concurrency | `report/MedicalReportService.java:220-232`, `report/MedicalReportAlertIntegrationService.java:120-129` | An attempt finishing during delete could leave an alert for a deleted report. **Fix:** delete clears the report's alerts first (failure still stops the delete), deletes file, legacy insights and document, then clears the alerts again (best effort); and every outcome alert reconciliation re-checks that the report still exists and removes what it just created when it does not. Tests: `MedicalReportServiceTests` (order, best-effort second clear), `MedicalReportAlertIntegrationServiceTests.outcomeAlertCreatedAfterTheReportWasDeletedIsRemovedAgain`. | Fixed |
| MR-8 | Low | Security / validation | `report/MedicalReportService.java:318-323`, `report/ReportFileSignatures.java` | The file type check trusted the client's extension and `Content-Type` only. **Fix:** the bytes must also match: `%PDF-` within the first 1,024 bytes, the PNG signature, or `FF D8 FF`; otherwise 400 `Unsupported file format.` before anything is stored. Tests: `MedicalReportServiceTests` (mislabeled and valid files). | Fixed |
| MR-9 | Low | Validation | `report/MedicalReportService.java:304-308` | `reportName` had no maximum length. **Fix:** at most 100 characters after trimming, otherwise 422 `Validation failed.` with `errors[0].field = "reportName"`; added to the upload contract and DTO spec. Tests: `MedicalReportServiceTests` (100 accepted, 101 rejected), `MedicalReportUploadHttpBoundaryTests.tooLongReportNameReturnsUnprocessableEntity`. | Fixed |
| MR-10 | Low | Reliability | `firebase/repository/FirestoreMedicalReportWriteRepository.java` (`deleteStaleUploading`) | An upload interrupted before processing left an `UPLOADING` document (and maybe a file) forever. **Fix:** the recovery pass deletes `UPLOADING` documents older than the threshold (guarded transaction that re-checks status and age) and then their file at the deterministic storage path. Tests: `FirestoreMedicalReportWriteRepositoryTests.staleUploadCleanup…`, `MedicalReportStaleProcessingRecoveryTests`. | Fixed |
| MR-11 | Low | Observability | `report/MedicalReportProcessingJob.java:221-249` | A processing failure was not logged. **Fix:** one WARN per failed attempt with the report id and a fixed category (`LIMIT_EXCEEDED`, `EXTRACTION`, `FILE_MISSING`, `STORAGE`, `PERSISTENCE`, `STACK_OVERFLOW`, `NO_USABLE_VALUES`, `UNEXPECTED`), never the exception message. Tests: `MedicalReportProcessingJobTests.processingFailureIsLoggedAsACategoryWithoutExceptionText`, `failureCategoriesAreFixedNamesPerFailureKind`. | Fixed |
| MR-12 | Low | Privacy rule | `docs/CODE_CONVENTIONS.md` (Logging, Privacy) | WARN lines include `reportId`/`alertId`, which the session brief disallowed but the conventions allowed. **Decision:** opaque record ids are allowed; names, health values, file content and tokens are never logged; AI Chat keeps its stricter rule. Stated in `CODE_CONVENTIONS.md`. Code unchanged. | Accepted (rule clarified) |
| MR-13 | Low | Docs | `shared/domain/medical-reports.md` (Architectural Interfaces, Asynchronous Processing), `docs/ARCHITECTURE.md` | Docs named classes that do not exist (`MedicalReportProcessingOrchestrator`, `MedicalReportRepository`, `ReferenceRangeCatalog`, `TrustedReferenceResolver`) and claimed backend retries that are only client-library retries. **Fix:** both documents now name `MedicalReportProcessingJob`, `MedicalReportReadRepository`/`MedicalReportWriteRepository`, `NativePdfTextExtractor`, `TrustedReferenceCatalog`/`ReferenceRangeResolver`, and describe the retries accurately. (Out of scope, not changed: `GoogleHealthRepository` in `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` also has no class.) | Fixed |
| MR-14 | Low | Errors | `common/exception/GlobalExceptionHandler.java` (`handleMalformedUpload`) | A malformed multipart body on `POST /api/v1/reports` ended as 500. **Fix:** 400 `Validation failed.` with `errors[0] = {field: "file", message: "Report upload could not be read."}`; the exception text is never returned. Test: `MedicalReportUploadHttpBoundaryTests.malformedMultipartReportUpload…` (raises the exception at the controller boundary, because MockMvc cannot produce a broken multipart body). | Fixed |
| MR-15 | Low | Correctness | `report/MedicalReportProcessingJob.java:172-176` | A report whose detected panel has no usable value becomes `FAILED`; a retry fails the same way. Matches the contract (`FAILED` includes "too unreadable"); now logged as `NO_USABLE_VALUES`. | Accepted |

### Tests

| Area | Tests |
|------|-------|
| `com.repocare.backend.report` (service, job, lifecycle, dispatcher, async config, controller, upload HTTP boundary, alert integration, stale recovery) | 111 |
| `report.extraction` (PDFBox, Document AI, layout reconstruction, processing limits) | 204 |
| `report.parsing` (detector, parsers, real-world and holdout regressions, negative values) | 176 |
| `report.rules` (catalog, units, reference resolution, flags, categorical bands) | 43 |
| `report.structured` (value/range parsing, pipeline, validator) | 41 |
| `report.testkit` (synthetic PDF reports) | 11 |
| Firestore/Storage: `FirestoreMedicalReportWriteRepositoryTests` 16, `MedicalReportExtractionMutationTests` 2, `FirebaseReportFileStorageTests` 4 | 22 |
| **Total** | **608**, plus the medical-report cases in the shared `FirestoreBoundedReadTests` and `FirestoreReadRepositorySortingTests` |

Top missing tests:

1. HTTP-level tests for `GET /reports/{id}`, `GET /reports/{id}/file`, `POST /reports/{id}/retry` and
   `DELETE /reports/{id}`: 401 without a token, 404 envelope for another user's report, 400 envelope for retrying a
   non-`FAILED` report. `MedicalReportControllerTests` calls the controller directly; only upload has MockMvc tests.
2. An encrypted or corrupt PDF falls back to OCR, and to `FAILED` when OCR is not configured, through the real
   `PdfBoxNativePdfTextExtractor`.
3. A real malformed multipart body against a running server (the MR-14 test raises the exception at the controller).
4. Two recovery passes racing on the same report against the Firestore emulator (the guard is unit-tested with mocks).

### Known limitations

- The native extraction time limit is checked between pages, so one pathological page can overrun it; the page cap,
  the OCR timeout and the 10-minute stale recovery bound the damage.
- A PDF that PDFBox cannot open goes to OCR without a page count; Document AI's own page limit for online requests
  applies there.
- Categorical lipid/glucose bands have deliberate decimal gaps (for example fasting glucose 100.5 mg/dL): a value in a
  gap gets `flag = null`. Pinned by `CategoricalReferencePolicyTests`; values converted from mmol/L can land in a gap.
- Duplicate uploads of the same file create separate reports; there is no content de-duplication in v1.
- Reprocessing a `COMPLETED` or `UNSUPPORTED` report is not supported; retry is `FAILED`-only by contract.
- The reports list has no pagination (contract decision); it no longer loads extracted text.

---

## Report Insights

### Summary

`GET /api/v1/reports/{reportId}/insight` matches `shared/api-contracts/report-insights.md` and
`shared/domain/report-insights.md`: ownership is checked before status (foreign and missing reports get the same 404),
only `COMPLETED` reports with measured values are eligible, only measured biomarkers appear in display order, the flag
is never recalculated, unknown stored flags are treated as `null`, a missing knowledge-base entry follows the documented
fallback and is logged with the biomarker code only, the `Accept-Language` rules are implemented as written, and nothing
is written to Firestore or sent to an AI provider. Results classified by RepoCare's own ranges or bands now always get
the standard-range wording.

### Findings

| ID | Severity | Area | File:line | Finding | Status |
|----|----------|------|-----------|---------|--------|
| RI-1 | Medium | Correctness (user-facing text) | `insight/ReportInsightService.java:133-136` | A `NORMAL` lipid or glucose result flagged by a built-in band (`referenceSource = NONE`, MR-2) got "This result is within the reference range printed on your report." although the report printed no range. **Fix:** after the `shared/domain/report-insights.md` update, `NONE` with a flag uses the standard-range wording like `TRUSTED_FALLBACK`: `fallbackNote` ("…so it was compared with a standard reference range.") + `fallbackNormal` or the direction text, in English and Arabic. The existing reviewed texts are reused, so `knowledgeVersion` is unchanged. A legacy biomarker without `referenceSource` keeps the report wording. Tests: `ReportInsightServiceTests.builtInBandFlagsWithSourceNoneUseStandardRangeWording…`, `legacyBiomarkerWithoutReferenceSourceKeepsReportRangeWording`. | Fixed |
| RI-2 | Low | Performance | `firebase/repository/FirestoreReportInsightCleanupRepository.java:28` | Deleting a report reads all of the user's legacy `reportInsights` documents. The collection is empty in development data, so the cost is one empty query per delete. | Accepted |

### Tests

| Area | Tests |
|------|-------|
| `com.repocare.backend.insight` (service, HTTP boundary, summary writer, Arabic counts, language, knowledge-base loading and content rules) | 87 |
| Legacy cleanup case in `FirestoreReadRepositorySortingTests` | 1 |

Top missing tests:

1. Accept-Language ties (`en;q=0.8, ar;q=0.8`): the first entry wins. Deterministic but not pinned.
2. An end-to-end lipid report without printed ranges (PDF → pipeline → insight) showing the standard-range wording.

### Known limitations

- `displayName` stays English in Arabic responses (V1 decision).
- The standard-range wording says the report "does not include a reference range for this result"; when the report did
  print a range that failed validation (for example a unit mismatch), that sentence is slightly imprecise. Changing the
  text needs a knowledge-base content release (`docs/REPORT_INSIGHTS_CONTENT.md`, new `knowledgeVersion`).
- AI Chat's knowledge-base explanations (`ai/chat/KnowledgeBaseExplanations.java`) were not changed in this session
  (`ai/**` out of scope); check them against the RI-1 rule in the AI Chat follow-up.

---

## Health Alerts

### Summary

`GET /api/v1/alerts` and `PATCH /api/v1/alerts/{alertId}/status` match `shared/api-contracts/alerts.md` for ownership
(UID from the token only), filters (invalid values 422), default hiding of `DISMISSED`, newest-first order, legacy
records without `reasonCode` excluded, idempotent transitions without timestamp rewrites, terminal `DISMISSED` (now
enforced inside a transaction), and 400 for the invalid transition. Medical Report generation follows the rules
(aggregate `ABNORMAL_BIOMARKER` with MEDIUM/HIGH by distinct codes, `REPORT_PROCESSING_FAILED` MEDIUM,
`REPORT_UNSUPPORTED` LOW, dedup by `uid + reasonCode + sourceType + sourceId`, retry and delete cleanup, alert failures
never change report status). Push content is generic and the data payload carries only `alertId`, `sourceType` and
`sourceId`.

### Findings

| ID | Severity | Area | File:line | Finding | Status |
|----|----------|------|-----------|---------|--------|
| HA-1 | Medium | Contract mismatch | `alert/HealthAlertService.java:115`, `alert/InvalidAlertStatusTransitionException.java` | `DISMISSED` → `READ` returned 422; `alerts.md` says 400. **Fix:** 400 `Validation failed.` with `errors[0] = {field: "status", message: "Dismissed alerts cannot be marked as read."}`; invalid or missing values stay 422. Contract and DTO spec state both cases. Test: `HealthAlertHttpBoundaryTests.dismissedToReadIsAnInvalidTransitionReturningBadRequest`. | Fixed |
| HA-2 | Medium | Concurrency | `alert/HealthAlertService.java:92-132`, `firebase/repository/FirestoreHealthAlertWriteRepository.java` (`updateStatus`) | Status update was read-then-unconditional-write: a concurrent `READ` could overwrite `DISMISSED`, and an alert deleted in between gave 500. **Fix:** the transition table runs inside one Firestore transaction on the stored alert (owner and `reasonCode` re-checked); only `status`, `readAt`, `dismissedAt`, `updatedAt` are written; a vanished alert is 404. Tests: `HealthAlertServiceTests` (races both ways, deleted alert), `FirestoreHealthAlertWriteRepositoryTests` (fields written, no write when unchanged/rejected, missing/foreign/legacy). | Fixed |
| HA-3 | Low | Performance | `firebase/repository/FirestoreHealthAlertReadRepository.java` (`findByUidAndAlertId`) | Finding one alert read all of the user's alerts. **Fix:** a by-ID document read with the owner checked before mapping, and a UID-scoped `alertId` query only as fallback (the same pattern as reports). Tests: `FirestoreBoundedReadTests` (one read with 40 alerts; foreign, legacy, missing; differing document ID). | Fixed |
| HA-4 | Low | Performance | `firebase/repository/FirestoreHealthAlertWriteRepository.java` (`deleteByUidAndSourceExceptReasonCodes`) | Source cleanup read all of the user's alerts. **Fix:** equality query on `uid`, `sourceType` and `sourceId` (no composite index), fields re-checked before deleting. Tests: `FirestoreHealthAlertWriteRepositoryTests.cleanupQueriesOnlyTheSourceAlerts…`, `FirestoreBoundedReadTests.sourceCleanupReadsOnlyThatSourcesAlerts`. | Fixed |
| HA-5 | Low | Reliability | `alert/HealthAlertNotificationDeliveryService.java:41-55` | FCM sends run synchronously on the report worker thread, one per registration. Bounded by the small registration list and isolated by try/catch. | Accepted |
| HA-6 | Low | Privacy rule | `alert/HealthAlertService.java`, `alert/HealthAlertNotificationDeliveryService.java` | WARN lines include `alertId`. Allowed by the MR-12 decision. | Accepted (rule clarified) |

### Tests

| Area | Tests |
|------|-------|
| `com.repocare.backend.alert` (service, HTTP boundary, notification delivery, FCM sender) | 44 |
| `FirestoreHealthAlertWriteRepositoryTests` | 6 |
| Alert cases in `FirestoreBoundedReadTests` and `FirestoreReadRepositorySortingTests` | 4 + 2 |
| Medical Report generation (`MedicalReportAlertIntegrationServiceTests`, counted under Medical Reports) | 13 |

Top missing tests:

1. The transactional status update against the Firestore emulator with two real concurrent requests (unit tests
   simulate the state read inside the transaction).
2. `GET /api/v1/alerts?sourceType=REPORT_INSIGHT` and `HEALTH_SUMMARY` at the HTTP boundary (covered at service level
   only).

### Known limitations

- Only Medical Reports produces alerts today; Profile, Device, Sensor and Meal Analysis triggers are future work.
- The alerts list still reads all of the user's alerts (filters are applied in Java); alerts are one per report outcome,
  so the set stays small.
- No read-all or unread-count endpoint (future scope).
- Flutter notification-client integration is future work; backend push is best effort with no delivery tracking.

---

# Session 2 (2026-11-25): Health Summary, Trends, Sensors and Devices, Google Health

Scope: Health Summary (score, `scoreBasis`, attention items), Trends (report and sensor trends), Sensors and Devices
(registration, readings, validation, `SUSPECT` handling, ordering and limits) and the Google Health integration (OAuth,
token encryption, sync, disconnect): backend code, tests, `shared/` contracts and `docs/`. Medtronic/CareLink was
skipped (feature flags are off in production). `ai/**` and `aichat/**` were not changed; the only look into them was
to confirm that AI chat's sensor context checks reading quality itself (`ai/context/PersonalContextRetrievalService.java`).

Rules for this session: review only, so no code or tests were changed. Logging was checked against
`docs/CODE_CONVENTIONS.md`: opaque record ids are allowed in WARN logs (MR-12); health values, names, tokens, OAuth codes,
state and keys are never allowed. Any change to `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS` handling must keep existing
encrypted tokens readable.

Every finding below is **Proposed**. Findings that need a decision are listed first.

### Decisions needed (team lead)

| Finding | Question | Recommendation |
|---------|----------|----------------|
| HS-1 | Change the `GOOD` sentence in `shared/domain/health-summary.md`. It says the ranges were "provided", which is not true when RepoCare's own ranges or bands set the flag. | "Your recent results are within their reference ranges." This follows the RI-1 rule. |
| SD-1 | How should duplicate sensor readings be detected? This needs a field name, a duplicate key, and the status code for a repeat (`200` with the stored reading, `201`, or `409`). | Add an optional `clientReadingId` (band serial + bootId + sequence, per the BLE protocol draft). A repeat returns `200` with the stored reading. |
| SD-2 | The Devices contract shows gateway and external-API registrations returning `201`, but the code returns `422`. Which one should change? | Update `shared/` to match the code: v1 accepts only `FLUTTER_BLE` and `MANUAL_TEST`. |
| GH-1 | Should only `invalid_grant` move a connection to `NEEDS_REAUTH` (which deletes the token)? | Yes. Any other `401` from the token endpoint becomes `502` and the token is kept. |
| GH-2 | OAuth account injection: fix it before the freeze (two-step completion, which changes the contract and Flutter), or accept and document it for the prototype? Is `REPOCARE_GOOGLE_HEALTH_ENABLED` on in production? | Fix it if the flag is on in production. If not, accept it and document it. |
| TR-1 | Should Trends use the same effective date as Health Summary (`reportDate`, else the Riyadh date of `uploadedAt`)? | Yes. Update `shared/domain/trends.md` first. |

### Shared contracts and docs changed

None. This session was review only. The only file changed is this document.

### Verification

Only the in-scope test classes were run (`./mvnw test -Dtest=…`: the `healthsummary`, `trend`, `device`, `sensor` and
`sensor.googlehealth` packages, plus the Firestore repository tests for Health Summary, Sensor Readings, provider
connections and health data). Result: **42 classes, 485 tests, 0 failures, 0 errors, 0 skipped.** Parameterized cases
are counted per case here, which is why this is higher than the per-method counts in the tables below. The full suite
was not run because nothing changed; the last full run is in Session 1: 5,734 tests.

---

## Health Summary

### Summary

`GET /api/v1/health-summary` and `HealthSummaryGenerationService.rebuild(uid)` match
`shared/api-contracts/health-summary.md` and `shared/domain/health-summary.md`:

- **Score basis.** `scoreBasis` always has `BMI`, `LIPIDS`, `GLUCOSE` in that order, and `healthScore` is non-null only
  when all three are `USED`. Both rules are enforced in the `HeartHealthScore` record constructor.
- **Overall status.** `attentionItems` is non-empty only for `ATTENTION`, and the status is independent of the score.
- **Evidence window and dates.** The 24-month window is inclusive and uses the Asia/Riyadh date. The effective date is
  `reportDate`, else the Riyadh date of `uploadedAt`. Reports are ordered by effective date, then `processedAt`, then
  `uploadedAt`, then `reportId`.
- **Evidence selection.** The newest measured evidence decides, with the documented stop rules. A bounded value counts
  only when its whole interval falls in one score band; `LT`, `LTE`, `GT` and `GTE` were each checked against
  `ScoreBands.contains`. Derived non-HDL is used only when both parts are `EQ` and come from the same report.
- **Profile rules.** Known-diabetes matching uses the documented terms and exclusions. BMI below 18.5 is not scored; it
  is attention evidence below 18.5 or at 30 and above.
- **Score history.** At most 90 items, one score version only. A `null` score removes today's item.
- **Failure handling.** If a rebuild fails, the last stored snapshot is returned (or the empty state). Only the exception
  class and its first stack frame are logged.
- **Alerts and devices.** `activeAlerts` holds the same alerts as `GET /alerts`: `UNREAD`/`READ` alerts with a
  `reasonCode`. Devices fill only the dashboard device fields.
- **Privacy.** `latestSummary` contains no biomarker values. The `uid` comes from the token only.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| HS-1 | Medium | Correctness (user-facing text) | `healthsummary/summary/LatestSummaryWriter.java:43`; `shared/domain/health-summary.md:786,817` | For `GOOD`, the summary says "Your recent results are within their provided reference ranges." But a lipid or glucose result can be `NORMAL` because of RepoCare's built-in bands (`referenceSource = NONE`, MR-2) or a trusted fallback range. In that case the report printed no range, so "provided" is wrong. This is the same issue RI-1 fixed for Report Insights. The wording comes from `shared/`. | Update the domain wording table and the `GOOD` examples in `shared/` first, using neutral text such as "Your recent results are within their reference ranges." Then update `LatestSummaryWriter`, `LatestSummaryWriterTests`, `HealthSummaryDomainExamplesTests` and the contract example. AI Chat reads `latestSummary`, so check its golden tests in the AI Chat follow-up. | S | Proposed |
| HS-2 | Low | Concurrency | `healthsummary/HealthSummaryGenerationService.java:121,154`; `healthsummary/history/ScoreHistory.java:34-47` | `scoreHistory` is read when the rebuild starts. The whole document is then replaced at the end, with no precondition. If two rebuilds run across Riyadh midnight (for example the dashboard and AI chat at 23:59:59 and 00:00:01), day D's history item can be lost: the day D+1 run read the history before the day D run wrote it. The contract allows "last write wins" only within the same day. | Do the history merge and the write in one Firestore transaction that reads `scoreHistory` again. Otherwise, use an update-time precondition and retry once. | S | Proposed |
| HS-3 | Low | Performance | `healthsummary/HealthSummaryGenerationService.java:104-123` | Every dashboard read and every AI context build reads all of the user's reports (projected, with biomarkers), all alerts, all devices and the summary document, then writes the summary. The cost grows with the user's history. The domain lists "writes on read" as a known limitation. | After the freeze: read only the reports inside the window plus the single latest report. Skip the write when the snapshot is unchanged apart from `lastUpdated`, which first needs a decision on what `lastUpdated` means. | M | Proposed |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.healthsummary`: generation 17, service 13, score 18, status 18, summary writer 14, latest report 6, domain examples 6, history 8, HTTP boundary 4, evidence (reports, glucose, lipids, bands, diabetes) 37 | 141 |
| `FirestoreHealthSummaryReadRepositoryTests` 4, `FirestoreHealthSummaryWriteRepositoryTests` 4 | 8 |

These are counts of test methods; each parameterized method counts once. Riyadh-date handling is covered
(`historyDayUsesRiyadhCalendar`, `EvidenceReportsTests`).

Top missing tests:

1. `GOOD` wording when the only flags come from built-in bands or a trusted fallback (needed for HS-1).
2. `401` without a token at the HTTP boundary. `HealthSummaryHttpBoundaryTests` covers the success, fallback and
   ownership cases only.
3. Two rebuilds on either side of Riyadh midnight (HS-2).

### Known limitations

- These are documented in the domain and kept as they are: age is a static profile value, diabetes is detected from
  free text, the latest report is not windowed, and the summary is written on every read.
- After a failed rebuild, the returned snapshot can still show a report deleted since the last successful rebuild. The
  next successful read corrects it.
- Sensor data never affects the score or status in V1. Devices fill only `connectedDevices` and `lastSensorSync`.

---

## Trends

### Summary

`GET /api/v1/trends` matches `shared/api-contracts/trends.md` and `shared/domain/trends.md`:

- **Validation.** An invalid category, `from > to`, or `limit ≤ 0` returns `400`. A malformed date or limit returns
  `400` with the field name.
- **Processing order.** Points are date-filtered first, then limited to the latest N, returned oldest first, and the
  direction is computed from those points.
- **Biomarker points.** Only `EQ` values are used, and the Medical Reports flag is kept as stored. The source date is
  `reportDate`.
- **Same-day and direction rules.** Identical same-day values count once. Conflicting same-day values are left out of
  the direction only. Two points always give `UNKNOWN`. Biomarker tolerances use EFLM noise floors, never lower than 5%.
- **Sensor trends.** Sensor trends come from Sensor Readings' daily means of `VALID` readings only, so `SUSPECT`,
  `INVALID` and `UNKNOWN` readings are excluded.
- **Storage and privacy.** No Trends collection exists, everything is scoped to the token's `uid`, and nothing is
  logged.
- **Health score trend.** `healthScoreTrend` is always `null`, as the contract states.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| TR-1 | Low | Consistency | `trend/TrendService.java:194,317-321` | A biomarker point needs `reportDate`, so a legacy `COMPLETED` report with `reportDate = null` never appears in Trends. Health Summary uses the Riyadh date of `uploadedAt` for the same report. A legacy report can therefore raise an attention item on the dashboard but never appear in a trend. This matches `trends.md` ("Use `reportDate`"), so the inconsistency is between the two domains. | Decision: use the Health Summary effective date in Trends and update `shared/domain/trends.md` first. Otherwise, document the difference. | S | Proposed |
| TR-2 | Low | Performance | `trend/TrendService.java:191-196` | Biomarker trends read all of the user's reports on every call. `from` and `to` are applied in memory. | After the freeze: query by an `effectiveDate` range once the backfill described in `docs/FIREBASE_STRUCTURE.md` exists. | M | Proposed |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.trend`: service 18, sensor service 10, direction calculator 7, HTTP boundary 7 + sensor HTTP boundary 2, controller 3 | 47 |

Top missing tests:

1. A legacy report without `reportDate` is left out of biomarker trends (pins TR-1 either way).
2. `limit` that cuts through a same-day pair with conflicting values (the direction and the summary text together).
3. A sensor trend when the daily-average read reaches its cap (SD-3), at the HTTP level.

### Known limitations

- `healthScoreTrend` is always `null`, even though Health Summary already stores the score history. This is
  documented in the contract. Reading the history is an M-sized change after the freeze.
- If one biomarker point has a different unit, the whole trend is left out. This fail-safe is deliberate and pinned by
  `incompatibleUnitsFailSafeByOmittingTheTrend`.
- The sensor-trend window is limited by the daily-average read cap (SD-3). Sensor directions use the generic 5%
  tolerance.

---

## Sensors and Devices

### Summary

`POST/GET /api/v1/sensor-readings`, `/latest`, and `GET/POST /api/v1/devices` match the ownership, quality and
storage rules of `shared/`:

- **Submission checks.** A submission must use source `FLUTTER_BLE` or `MANUAL_TEST`, a supported reading type, the
  exact normalized unit, and a finite value above zero. `recordedAt` must be at most 5 minutes in the future and at
  most 7 days old. The device is looked up by `uid` and `deviceId` together, so another user's device gives `404`.
- **Quality.** Quality comes from inclusive backend thresholds. `SUSPECT` readings are stored and returned with their
  quality, but are left out of daily means.
- **Atomic save.** The reading and the device's sync state are saved in one atomic batch.
- **Reads.** Reads use UID-scoped Firestore queries with index-backed ordering and limits: default 50, maximum 200,
  and any other value returns `422`.
- **Device registration.** Registration trims the name and limits it to 60 characters. A second device with the same
  type and source returns `409`. Device reads by id check the owner before mapping.
- **Logging.** Nothing in these paths logs values or names.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| SD-1 | Medium | Data correctness / contract | `sensor/SensorReadingService.java:145-179` (random id at `:161`); `shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md:125` | Duplicate readings are not detected. Every `POST` stores a new reading with a random id. The DTO spec says the backend validates "whether the reading is duplicated". The BLE protocol draft (`hardware/protocols/REPOCARE_BAND_BLE_PROTOCOL.md` §8–9) resends buffered results until the backend reply is ACKed, keyed by `serial + bootId + sequence`. So one lost response stores the same measurement twice. History shows it twice, and the Trends daily mean counts it twice. This is not live yet because Flutter has no BLE submission code. | Add an optional idempotency field to the request (a `shared/` change). Make the document id a hash of `uid`, `deviceId`, and the idempotency field, or of `readingType + recordedAt` when the field is missing. Create the reading only if it does not exist, inside the existing batch. A repeat returns the stored reading. | M | Proposed |
| SD-2 | Medium | Contract mismatch | `device/DeviceService.java:31,68-71`; `shared/api-contracts/devices.md` (register examples); `shared/dto-specs/Devices/RegisterDeviceRequest.md` (gateway and glucose API examples) | The contract shows `RASPBERRY_PI_GATEWAY` (with `gatewayId`) and `EXTERNAL_API` registrations returning `201`. The code returns `422` for every source except `FLUTTER_BLE` and `MANUAL_TEST`, and rejects any `gatewayId`. `DeviceRegisterHttpBoundaryTests.gatewayAndExternalSourcesReturnUnprocessableEntity` pins the `422`. By the rules `shared/` wins, but the code looks deliberate: gateway ingestion is `FUTURE` in `hardware-ingestion.md`. | Decision. Recommended: update both `shared/` files to say that v1 registration accepts only `FLUTTER_BLE` and `MANUAL_TEST`, returns `422` otherwise, and requires `gatewayId = null`; mark the other examples `FUTURE`. No code change. | S | Proposed |
| SD-3 | Low | Bounded results | `sensor/SensorReadingService.java:57,126-143`; `sensor/SensorDailyAggregator.java:43-45` | Daily means read at most 2,000 readings per type. At the band's default 10-minute interval (144 per day), the 30-day Trends window covers only about 13 days. At a 1-minute interval it covers about 1 day, and a longer `from` returns the same days. The cap is documented, but the window gets shorter without any signal to the user. This becomes Medium once BLE submission ships. | Run one small query per Riyadh day, or store daily aggregates when readings are submitted (the domain lists this as an open question). | M | Proposed |
| SD-4 | Low | Validation / contract | `sensor/SensorReadingController.java:32-44`; `sensor/SensorReadingService.java:85-101` | `GET /sensor-readings` does not reject `from > to`; it returns an empty list. A malformed `from`, `to` or `limit` gets Spring's default `400 Bad request.` with no `errors`. The contract lists `422` "Invalid filter value". | Reject `from > to` with `422` (field `from`). For this controller, map `MethodArgumentTypeMismatchException` to `422` with the field name, the same way `TrendExceptionHandler` returns the field for Trends. | S | Proposed |
| SD-5 | Low | Docs | `sensor/SensorReadingService.java:43-44,206-214` | The `recordedAt` window (at most 5 minutes ahead, at most 7 days old) is enforced and tested. It is not stated in `shared/api-contracts/sensor-readings.md`, the DTO spec or the domain. | Add the rule and its two messages to the contract and the DTO spec. | S | Proposed |
| SD-6 | Low | Validation | `device/DeviceService.java:98-108` | `deviceName` accepts control characters and line breaks. The name is shown on the dashboard and copied into every reading. | Reject ISO control characters with `422` (field `deviceName`), in the code and in the DTO spec. | S | Proposed |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.sensor` (Band path): service 23, HTTP boundary 9, daily aggregator 8 | 40 |
| `com.repocare.backend.device`: service 11, register HTTP boundary 5 | 16 |
| `FirestoreSensorReadingReadRepositoryTests` 14, `FirestoreSensorReadingSubmissionRepositoryTests` 2 | 16, plus the device and sensor cases in `FirestoreBoundedReadTests` |

Top missing tests:

1. Submitting the same reading twice (after SD-1 is decided).
2. HTTP-level `GET /sensor-readings` with `from > to` and with malformed parameters (SD-4).
3. HTTP-level `GET /devices/{id}` for another user's device returns `404`. This is covered at service level only.
4. `/latest` with two devices of the same type, where one device's readings are older than the 20 newest of the other.

### Known limitations

- **One device per type and source, and no unlink.** A user can have one device per `deviceType` + `connectionSource`,
  and `DELETE /devices/{id}` is contracted but not implemented. A replaced band therefore cannot be registered. The
  duplicate check is read-then-write (accepted in the contract).
- **Band serial not stored.** The BLE protocol draft uses the band serial as the band's identity, but
  `RegisterDeviceRequest` has no serial field.
- **`/latest` can miss a device.** For each reading type it looks at the newest 20 readings. A second device whose
  readings are all older than those 20 is left out.
- **Device status.** Every reading sets the device to `SYNCED`. Nothing produces `LOW_BATTERY` yet.
- **Retention and gateway.** Raw readings are kept with no time limit (open in the domain). Gateway ingestion is
  `FUTURE`.
- **No live readings yet.** Flutter BLE submission is not implemented, so production has no Band readings.

---

## Google Health

### Summary

The integration exists only when `REPOCARE_GOOGLE_HEALTH_ENABLED=true`, and it matches
`shared/api-contracts/google-health.md` and `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md`:

- **OAuth.** The OAuth `state` is 32 random bytes. Only its SHA-256 hash is stored, and it is consumed once inside a
  transaction (10-minute TTL; abandoned states are removed by the TTL policy in the deployment checklist). PKCE uses
  S256, and the verifier is stored encrypted, bound to the user. The scopes are read-only and request offline access.
- **Callback.** The callback never throws. It always redirects with one of the fixed result codes and never puts a
  token or code in the URL. The response has `Cache-Control: no-store` and `Referrer-Policy: no-referrer`.
- **Token storage.** Refresh tokens use AES-256-GCM with a random IV, are bound to `uid:GOOGLE_HEALTH:refresh-token`,
  and are stored with their key id. Old keys stay readable, and a token is re-encrypted with the active key on its next
  refresh. Startup fails if the active key id is unknown or a key is not 32 bytes. Access tokens are never stored.
- **Account link.** One Google account can be linked to only one RepoCare user, enforced by a transaction.
  `already_linked` never revokes the grant that the other user shares.
- **Disconnect.** Disconnect revokes the grant (best effort), deletes the token, releases the link, and keeps the
  stored data.
- **Sync.** Sync has throttles (an app-open sync is skipped within 15 minutes; a manual sync within 60 seconds gets
  `429` with `Retry-After`), a lease, a 200-call budget and a 20-second time budget. Metrics are worked through one
  chunk each in turn, with a checkpoint after every chunk. Bucket and session replacement is idempotent. A failure in
  one metric gives `PARTIAL` and does not stop the others, and `invalid_grant` moves the connection to `NEEDS_REAUTH`.
- **Data deletion.** Deletion is separate from disconnect, needs `confirm: true`, runs in batches, can resume, and
  holds the lease.
- **Logging.** Logs contain only the `uid`, reason codes, HTTP status, class names and counts. They never contain
  tokens, codes, state, health values or the Google user id.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| GH-1 | Medium | Reliability / token safety | `sensor/googlehealth/GoogleHealthConnectionService.java:87-95`; `firebase/repository/FirestoreProviderConnectionRepository.java:216-232` | `accessGrant` treats any HTTP `401` from the token endpoint like a revoked grant. It marks the connection `NEEDS_REAUTH`, and `markNotConnected` deletes `encryptedRefreshToken`. Google answers `401 invalid_client` when the client ID or secret is wrong, for example after a mistyped or rotated `REPOCARE_GOOGLE_HEALTH_CLIENT_SECRET`. One configuration mistake therefore deletes every user's refresh token on their next sync, and every user has to reconnect. A revoked or expired grant is `400 invalid_grant`, which is already handled separately. | Only `invalid_grant` leads to `NEEDS_REAUTH`. Any other `401` from the token endpoint is thrown as `GoogleHealthApiException`: the user gets `502` and the token is kept. Log it at WARN with the reason code. Add a test for `invalid_client`. | S | Proposed |
| GH-2 | Medium | Security (OAuth account injection) | `sensor/googlehealth/GoogleHealthOAuthService.java:95-180`; `sensor/googlehealth/GoogleHealthController.java:71-82` | The callback links the Google grant to the `uid` that started the flow. Nothing checks that the same app session finishes it. An attacker can call `/connect` with their own account and send the `authorizationUrl` to a victim. If the victim consents within 10 minutes, the victim's Google Health data syncs into the attacker's RepoCare account and is readable through `/sensor-readings/daily|samples|sessions`. State and PKCE do not stop this, because both belong to the attacker. It needs social engineering and the victim's explicit consent on Google's screen. | Two-step completion. The callback stores the result, keyed by a one-time completion code, and puts only that code in the app redirect. Flutter then calls an authenticated `POST /devices/google-health/connect/complete`, and the backend saves the connection only if the caller's `uid` matches the state's `uid`. `consumeOwned` already does this check for Medtronic. This changes the contract and Flutter. | M | Proposed |
| GH-3 | Medium | Reliability / concurrency | `sensor/googlehealth/GoogleHealthSyncService.java:46,122-129,281-290`; `sensor/googlehealth/GoogleHealthHttp.java:19,30-52`; `sensor/googlehealth/GoogleHealthConfiguration.java:29`; `sensor/googlehealth/GoogleHealthApiClient.java:21`; `sensor/googlehealth/GoogleHealthDataDeletionService.java:60-61` | The 20-second budget is checked only between chunks. One chunk can make up to 50 pages, each with 3 attempts of up to 20 seconds plus `Retry-After` waits of up to 10 seconds. So `POST /sync` can block for minutes when Google is slow and outlive the 2-minute lease, which has no fencing. A second sync, or a data deletion, can then take the lease while the first sync is still writing. A deletion can report `DONE` and then see the data written again by the earlier sync. | Pass the deadline into `GoogleHealthHttp`: start no new attempt or page after it, and cap each call's timeout at the time left. Fence the lease with a token, as `ProviderSyncLease` does for Medtronic, and check the token before each write. | M | Proposed |
| GH-4 | Low | Token key handling | `sensor/googlehealth/GoogleHealthTokenCipher.java:56-59,77-101`; `sensor/googlehealth/GoogleHealthConnectionService.java:84-85` | A key id that appears twice in `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS` silently keeps the last entry. Tokens encrypted with the earlier key can no longer be decrypted, and startup gives no error. A token that cannot be decrypted (removed key, or a stored record with no `keyId`, which causes an NPE in `Map.copyOf(...).get(null)`) gives `500` on every sync while the status still shows `CONNECTED`. | Fail at startup when a key id is duplicated or empty. Map a decryption failure to a fixed `503` "temporarily unavailable" and a WARN with category `TOKEN_KEY_UNAVAILABLE` and the key id. Never map it to `NEEDS_REAUTH`, which would delete the token: restoring the key must recover every user. | S | Proposed |
| GH-5 | Low | Concurrency | `sensor/googlehealth/GoogleHealthConnectionService.java:53-74,96-100`; `firebase/repository/FirestoreProviderConnectionRepository.java:163-168` | Disconnect does not take the sync lease. A sync already running keeps calling Google until its budget ends. If it reaches `updateRefreshToken` after the disconnect (key rotation or a new refresh token), the revoked token is written back onto the `DISCONNECTED` record. This contradicts "deletes the stored token". | Make `updateRefreshToken` a transaction that writes only while the status is `CONNECTED`. Optionally, have disconnect wait for or take the lease. | S | Proposed |
| GH-6 | Low | Reliability | `sensor/googlehealth/GoogleHealthSyncService.java:520-533`; `sensor/googlehealth/GoogleHealthApiClient.java:46-59` | Paired-device metadata is optional, but a `lastSyncTime` that `Instant.parse` cannot read throws `DateTimeParseException`. `pairedWearables` catches only `GoogleHealthApiException`, so the whole sync fails with `500`. | Catch `RuntimeException` in `pairedWearables` (keep the previous list), or parse the time leniently and use `null` when it cannot be read. | S | Proposed |
| GH-7 | Low | Docs | `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md:286-287`; `sensor/googlehealth/GoogleHealthSyncService.java:361-381` | The design says "A Health API `401` → refresh once, retry once". The code does not retry: a `401` marks the metric `ERROR` until the next sync. The access token is refreshed at the start of each sync, so a `401` during the 20-second budget is unlikely. Correction to session 1: the MR-13 note said `GoogleHealthRepository` has no class. It is the Flutter repository (`mobile-app/lib/features/devices/data/repositories/google_health_repository.dart`), so the design doc is correct there. | Update the design doc to describe what the code does. | S | Proposed |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.sensor.googlehealth`: sync 21, clients 12, OAuth 11, data point mapper 10, HTTP boundary 10, connection 9, token cipher 6, data deletion 4 | 83 |
| `HealthDataReadServiceTests` (daily, samples and sessions reads) | 6 |
| Firestore: `FirestoreProviderRepositoriesTests` 6, `FirestoreHealthDataRepositoriesTests` 3, `FirestoreHealthSampleMergeTests` 4, `HealthSampleMergerTests` 20 | 33 |

Top missing tests:

1. A `401 invalid_client` from the token endpoint keeps the token and the `CONNECTED` status (GH-1).
2. Key rotation through `accessGrant`. A token encrypted with an old key is re-encrypted with the active key and saved.
   `needsRotation` is tested only in `GoogleHealthTokenCipherTests`.
3. A key that is removed or duplicated (GH-4), and a stored record without `keyId`.
4. A disconnect while a sync is running (GH-5), and a deletion racing a sync after the lease expired (GH-3).

### Known limitations

- **Testing mode.** While the consent screen is in Testing mode, refresh tokens expire after 7 days, so users see
  `NEEDS_REAUTH` every week until Google verifies the app.
- **On-demand sync.** Sync runs only on demand (app open or manual); there is no background sync.
- **Latest readings flag.** Google Health data reaches `sensorReadings`, the dashboard and AI only when
  `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED` is on (it is off by default). If it is turned on, the latest heart
  rate is stored as `VALID` when in range, and SpO2 is stored as a daily average dated 12:00 UTC. Sensor trends would
  then count both as Band-like readings. Review this before enabling the flag.
- **Revocation failure.** If revocation fails during disconnect, the grant stays active at Google until the user
  removes it in their Google account. The local token is deleted either way.
- **Abandoned states.** Abandoned OAuth states are removed only by the console TTL policy on `oauthStates.expiresAt`.
