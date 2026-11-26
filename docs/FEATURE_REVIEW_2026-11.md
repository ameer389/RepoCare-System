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
| MR-13 | Low | Docs | `shared/domain/medical-reports.md` (Architectural Interfaces, Asynchronous Processing), `docs/ARCHITECTURE.md` | Docs named classes that do not exist (`MedicalReportProcessingOrchestrator`, `MedicalReportRepository`, `ReferenceRangeCatalog`, `TrustedReferenceResolver`) and claimed backend retries that are only client-library retries. **Fix:** both documents now name `MedicalReportProcessingJob`, `MedicalReportReadRepository`/`MedicalReportWriteRepository`, `NativePdfTextExtractor`, `TrustedReferenceCatalog`/`ReferenceRangeResolver`, and describe the retries accurately. (Corrected in session 2, GH-7: `GoogleHealthRepository` in `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` is the Flutter repository `mobile-app/lib/features/devices/data/repositories/google_health_repository.dart`, so that document is correct.) | Fixed |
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

# Session 2 (2026-11-25, fixes 2026-11-26): Health Summary, Trends, Sensors and Devices, Google Health

Scope: Health Summary (score, `scoreBasis`, attention items), Trends (report and sensor trends), Sensors and Devices
(registration, readings, validation, `SUSPECT` handling, ordering and limits) and the Google Health integration (OAuth,
token encryption, sync, disconnect): backend code, tests, `shared/` contracts and `docs/`. Medtronic/CareLink was
skipped (feature flags are off in production); its test double only gained a stub for the new lease method.

The session ran in two steps: the review on 2026-11-25 (every finding Proposed), then the team lead's decisions and
the fixes on 2026-11-26 (branch `fix/review-2`), after which every finding below is Fixed or Accepted.

Rules for the fix step: `shared/` first, then code and tests; no new Firestore composite index and no change to
`firestore.indexes.json`; `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS` values, the encryption format and the active key are
unchanged; `REPOCARE_AI_INTENT_ENABLED` stays `false`. Logs never contain health values, names, tokens, OAuth codes or
keys; opaque ids (`uid`, key id) are allowed at WARN (MR-12). `ai/**` was changed only for the RI-1 follow-up below.

### Decisions (team lead, 2026-11-26)

| Finding | Decision |
|---------|----------|
| HS-1 | The `GOOD` sentence is "Your recent results are within their reference ranges." `shared/` first, then code and tests. |
| RI-1 follow-up | Check `ai/chat/KnowledgeBaseExplanations.java` for wording that calls the range the report's; change only that wording. |
| SD-1 | Optional `clientReadingId` (Band serial + `bootId` + sequence). Deterministic document id; a repeat returns `200` with the stored reading; no new index, no extra query. Without it, behaviour is unchanged. |
| SD-2 | `shared/` changes to match the code: registration accepts only `FLUTTER_BLE` and `MANUAL_TEST` (`422` otherwise). No code change. |
| GH-1 | Only `invalid_grant` means "needs reconnect" and deletes the refresh token. Any other token-endpoint `401`/`4xx` keeps the token and returns `502`; log the error code only. |
| GH-2 | Do not build the two-step completion now. Keep the state at 10 minutes, single use and bound to the `uid`; document the full design as a known limitation. **Accepted (mitigated)**: the fix needs a Flutter deep-link change at code freeze, and the attack needs social engineering and the victim's consent. |
| GH-3 | A sync must never outlive its lock: time limit inside chunks and/or lock renewal; deletion wins over an older sync. |
| GH-4 | A decryption failure never means "needs reconnect" and never deletes the token: `503`, key id only in logs. A duplicate key id logs an `ERROR` (id only) and does not fail startup. Never change how tokens are encrypted or which key is active. |
| TR-1 | Trends uses the Health Summary effective date (`reportDate`, else the Riyadh date of `uploadedAt`). `shared/domain/trends.md` first. |
| GH-7 | Correct the MR-13 note. |
| Low findings | Fix every Low with effort S that needs no further decision; accept the others with a reason. |

### Shared contracts and docs changed

| File | Change |
|------|--------|
| `shared/domain/health-summary.md`, `shared/dto-specs/health-summary/GetHealthSummaryResponse.md` | `GOOD` sentence without "provided" (composition rule, reference wording, examples); Decision Log D12 (HS-1). |
| `shared/domain/trends.md`, `shared/dto-specs/Trends/TrendPointResponse.md` | Biomarker source date is the Health Summary effective date; decision log (TR-1). |
| `shared/api-contracts/sensor-readings.md` | Duplicate submissions with `clientReadingId` (`201` first, `200` repeat, example); `recordedAt` window and messages (SD-5); `GET` `from > to` and malformed `from`/`to`/`limit` → `422` with the field (SD-4). |
| `shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md` | `clientReadingId` field, format rule, Band key format `{serial}-{bootId}-{sequence}`, Duplicate Detection; validation messages (SD-1, SD-5). |
| `shared/domain/sensor-readings.md` | Submission time window and duplicates; decision log (SD-1, SD-5). |
| `shared/api-contracts/devices.md`, `shared/dto-specs/Devices/RegisterDeviceRequest.md` | v1 registration accepts `FLUTTER_BLE` and `MANUAL_TEST` only, `gatewayId = null`; gateway and external-API examples marked `FUTURE` (`422`); `deviceName` control characters → `422` (SD-2, SD-6). |
| `shared/api-contracts/google-health.md` | `502` for non-`invalid_grant` token errors, `503` for an undecryptable token, `PARTIAL` after a lease takeover; state lifetime cap and the GH-2 limitation. |
| `shared/domain/ai-chat.md` | The three knowledge-base direction sentences no longer say "in this report" (RI-1 follow-up). |
| `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` | §7.4 refresh failures (GH-1), undecryptable token (GH-4), Health API `401` as implemented (GH-7), rotated token (GH-5); §9.2 lease fencing (GH-3); §9.4 error table; §13 risk row; new §17 GH-2 limitation with the two-step design. |
| `docs/FIREBASE_STRUCTURE.md` | `sensorReadings` document id for `clientReadingId`; `healthSummary` history merged in a transaction; `providerConnections` lease renewal and conditional token write. |

### Verification

`./mvnw clean test`: **5,802 tests, 0 failures, 0 errors, 2 skipped** (`MealAiLiveTest` and
`ChatLiveEvalTest`, live tests that are off by default). Before the fixes: 5,734 tests, 0 failures, 0 errors, 2 skipped
(clean copy of `5f1a234`). AI Chat packages (`ai`, `aichat`) after the RI-1 follow-up: 4,053 tests, 0 failures.

---

## Health Summary

### Summary

`GET /api/v1/health-summary` and `HealthSummaryGenerationService.rebuild(uid)` match
`shared/api-contracts/health-summary.md` and `shared/domain/health-summary.md`:

- **Score basis.** `scoreBasis` always has `BMI`, `LIPIDS`, `GLUCOSE` in that order, and `healthScore` is non-null only
  when all three are `USED`. Both rules are enforced in the `HeartHealthScore` record constructor.
- **Overall status.** `attentionItems` is non-empty only for `ATTENTION`, and the status is independent of the score.
- **Evidence window and dates.** The 24-month window is inclusive and uses the Asia/Riyadh date. The effective date is
  `reportDate`, else the Riyadh date of `uploadedAt` (now `RepoCareTime.reportEffectiveDate`, shared with Trends).
  Reports are ordered by effective date, then `processedAt`, then `uploadedAt`, then `reportId`.
- **Evidence selection.** The newest measured evidence decides, with the documented stop rules. A bounded value counts
  only when its whole interval falls in one score band; `LT`, `LTE`, `GT` and `GTE` were each checked against
  `ScoreBands.contains`. Derived non-HDL is used only when both parts are `EQ` and come from the same report.
- **Profile rules.** Known-diabetes matching uses the documented terms and exclusions. BMI below 18.5 is not scored; it
  is attention evidence below 18.5 or at 30 and above.
- **Score history.** At most 90 items, one score version only. A `null` score removes today's item. The history is now
  merged inside the write transaction (HS-2).
- **Failure handling.** If a rebuild fails, the last stored snapshot is returned (or the empty state). Only the exception
  class and its first stack frame are logged.
- **Alerts and devices.** `activeAlerts` holds the same alerts as `GET /alerts`: `UNREAD`/`READ` alerts with a
  `reasonCode`. Devices fill only the dashboard device fields.
- **Privacy.** `latestSummary` contains no biomarker values. The `uid` comes from the token only.

### Findings

| ID | Severity | Area | File:line | Finding | Fix / reason | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| HS-1 | Medium | Correctness (user-facing text) | `healthsummary/summary/LatestSummaryWriter.java:43`; `shared/domain/health-summary.md:786,817` | For `GOOD`, the summary said "Your recent results are within their provided reference ranges." A lipid or glucose result can be `NORMAL` because of RepoCare's built-in bands (`referenceSource = NONE`, MR-2) or a trusted fallback range; the report then printed no range, so "provided" was wrong. Same issue as RI-1. | `shared/` first (domain wording table, `GOOD` examples, DTO examples, Decision Log D12), then `LatestSummaryWriter`: "Your recent results are within their reference ranges." AI Chat has no golden test on this sentence. Tests: `HealthSummaryGenerationServiceTests.goodWordingDoesNotSayProvidedWhenFlagsComeFromBuiltInBandsOrTrustedFallback`, `LatestSummaryWriterTests` (reference wording), `HealthSummaryDomainExamplesTests`. | S | Fixed |
| HS-2 | Low | Concurrency | `healthsummary/HealthSummaryGenerationService.java:121,154`; `healthsummary/history/ScoreHistory.java:34-47` | `scoreHistory` was read when the rebuild started and the whole document replaced at the end, so two rebuilds across Riyadh midnight could lose day D's item. | The snapshot is written by `HealthSummaryWriteRepository.replaceMergingScoreHistory`: one Firestore transaction reads the stored `scoreHistory`, applies `ScoreHistory.update(stored, today, score)` and writes the document. The generation service no longer reads the summary first. Tests: `HealthSummaryGenerationServiceTests.rebuildsOnEitherSideOfRiyadhMidnightKeepBothDaysWhateverOrderTheyWriteIn`, `historyDayUsesRiyadhCalendar`; `FirestoreHealthSummaryWriteRepositoryTests.mergingReplaceReadsStoredHistoryInsideTheTransactionAndWritesTheMergedDocument`, `mergingReplaceStartsFromEmptyHistoryWhenNoDocumentIsStored`, `mergingReplaceFailureMapsToPersistenceException`. | S | Fixed |
| HS-3 | Low | Performance | `healthsummary/HealthSummaryGenerationService.java:104-123` | Every dashboard read and AI context build reads all of the user's reports, alerts and devices, then writes the summary. Documented as "writes on read". | Effort M and needs a decision on what `lastUpdated` means before the write can be skipped. After the freeze: read only the window plus the latest report; skip unchanged writes. | M | Accepted |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.healthsummary`: generation 19, service 13, score 18, status 18, summary writer 14, latest report 6, domain examples 6, history 8, HTTP boundary 4, evidence (reports, glucose, lipids, bands, diabetes) 37 | 143 |
| `FirestoreHealthSummaryReadRepositoryTests` 4, `FirestoreHealthSummaryWriteRepositoryTests` 7 | 11 |

These are counts of test methods; each parameterized method counts once. Riyadh-date handling is covered
(`historyDayUsesRiyadhCalendar`, `EvidenceReportsTests`). The test helper `TransactionalSummaryWriter` simulates the
history-merging transaction on the mock writer.

Top missing tests:

1. `401` without a token at the HTTP boundary. `HealthSummaryHttpBoundaryTests` covers the success, fallback and
   ownership cases only.
2. Two real concurrent rebuilds against the Firestore emulator (the transaction is unit-tested with mocks).

### Known limitations

- These are documented in the domain and kept as they are: age is a static profile value, diabetes is detected from
  free text, the latest report is not windowed, and the summary is written on every read (HS-3).
- After a failed rebuild, the returned snapshot can still show a report deleted since the last successful rebuild. The
  next successful read corrects it.
- Two rebuilds still follow "last write wins" for every field except `scoreHistory`, which is merged.
- Sensor data never affects the score or status in V1. Devices fill only `connectedDevices` and `lastSensorSync`.
- Out of this session's scope, noticed: the Medical Reports `ABNORMAL_BIOMARKER` alert message (`shared/api-contracts/alerts.md:180`)
  says "outside their provided reference ranges"; the same RI-1/HS-1 reasoning may apply. Not changed.

---

## Trends

### Summary

`GET /api/v1/trends` matches `shared/api-contracts/trends.md` and `shared/domain/trends.md`:

- **Validation.** An invalid category, `from > to`, or `limit ≤ 0` returns `400`. A malformed date or limit returns
  `400` with the field name.
- **Processing order.** Points are date-filtered first, then limited to the latest N, returned oldest first, and the
  direction is computed from those points.
- **Biomarker points.** Only `EQ` values are used, and the Medical Reports flag is kept as stored. The source date is
  the report's effective date: `reportDate`, else the Riyadh date of `uploadedAt` (TR-1).
- **Same-day and direction rules.** Identical same-day values count once. Conflicting same-day values are left out of
  the direction only. Two points always give `UNKNOWN`. Biomarker tolerances use EFLM noise floors, never lower than 5%.
- **Sensor trends.** Sensor trends come from Sensor Readings' daily means of `VALID` readings only, so `SUSPECT`,
  `INVALID` and `UNKNOWN` readings are excluded.
- **Storage and privacy.** No Trends collection exists, everything is scoped to the token's `uid`, and nothing is
  logged.
- **Health score trend.** `healthScoreTrend` is always `null`, as the contract states.

### Findings

| ID | Severity | Area | File:line | Finding | Fix / reason | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| TR-1 | Low | Consistency | `trend/TrendService.java:194,317-321` | A biomarker point needed `reportDate`, so a legacy `COMPLETED` report with `reportDate = null` never appeared in Trends, while Health Summary used it (Riyadh date of `uploadedAt`) and could raise an attention item from it. | `shared/domain/trends.md` and `TrendPointResponse.md` first, then `TrendService` uses `RepoCareTime.reportEffectiveDate(reportDate, uploadedAt)` (now also used by Health Summary's `EvidenceReports.effectiveDate`) for the point date and the `from`/`to` filter. A report with neither date is still left out. Tests: `TrendServiceTests.reportWithoutReportDateUsesTheRiyadhDateOfUploadedAtLikeHealthSummary`, `dateFiltersApplyToTheEffectiveDateOfAReportWithoutReportDate`, `eligibilityUsesCompletedExactValuesAndPreservesMedicalTruth`. | S | Fixed |
| TR-2 | Low | Performance | `trend/TrendService.java:191-196` | Biomarker trends read all of the user's reports on every call; `from` and `to` are applied in memory. | Effort M: needs the `effectiveDate` backfill described in `docs/FIREBASE_STRUCTURE.md` before a range query is possible. After the freeze. | M | Accepted |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.trend`: service 20, sensor service 10, direction calculator 7, HTTP boundary 7 + sensor HTTP boundary 2, controller 3 | 49 |

Top missing tests:

1. `limit` that cuts through a same-day pair with conflicting values (the direction and the summary text together).
2. A sensor trend when the daily-average read reaches its cap (SD-3), at the HTTP level.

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
  most 7 days old (now in the contract). The device is looked up by `uid` and `deviceId` together, so another user's
  device gives `404`.
- **Duplicates.** An optional `clientReadingId` makes a resend safe (SD-1).
- **Quality.** Quality comes from inclusive backend thresholds. `SUSPECT` readings are stored and returned with their
  quality, but are left out of daily means.
- **Atomic save.** The reading and the device's sync state are saved in one atomic batch (or, with
  `clientReadingId`, one transaction).
- **Reads.** Reads use UID-scoped Firestore queries with index-backed ordering and limits: default 50, maximum 200.
  Any invalid filter value, including `from > to` and a malformed `from`/`to`/`limit`, returns `422` with the field.
- **Device registration.** Registration trims the name, limits it to 60 characters and rejects control characters. A
  second device with the same type and source returns `409`. Device reads by id check the owner before mapping.
- **Logging.** Nothing in these paths logs values or names.

### Findings

| ID | Severity | Area | File:line | Finding | Fix / reason | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| SD-1 | Medium | Data correctness / contract | `sensor/SensorReadingService.java:145-179` (random id at `:161`); `shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md:125` | Duplicate readings were not detected: every `POST` stored a new reading with a random id, while the Band resends a buffered result until the backend reply is ACKed. One lost response stored a measurement twice (history and daily means counted it twice). | `shared/` first (DTO spec, contract, domain). Optional `clientReadingId` (1–64 of `A-Z a-z 0-9 . _ : -`, Band format `{serial}-{bootId}-{sequence}`). The document id is `reading_` + SHA-256 of `uid`, `readingType`, `clientReadingId`; one transaction reads that one document and either creates the reading and marks the device synced, or returns the stored reading and writes nothing. First submit `201`; repeat `200` "Sensor reading already submitted." with the stored reading unchanged; another user (or another reading type) gets its own reading. Without `clientReadingId`, unchanged. No query, no new index. `readingType` is part of the key because one Band result carries heart rate, SpO2 and temperature under one `serial + bootId + sequence` (protocol draft §12); keyed on `uid + clientReadingId` alone, the second reading type of a result would have been dropped as a repeat. Tests: `SensorReadingServiceTests.firstSubmitWithClientReadingIdIsCreatedUnderADeterministicIdInOneTransaction`, `repeatWithTheSameClientReadingIdReturnsTheStoredReadingUnchangedAndNotCreated`, `sameClientReadingIdForAnotherUserOrAnotherReadingTypeIsASeparateReading`, `anotherUsersSubmissionWithTheSameClientReadingIdUsesItsOwnDocumentAndIsCreated`, `aStoredReadingOfAnotherUserIsNeverReturned`, `withoutClientReadingIdEverySubmitIsANewRandomReading`, `malformedClientReadingIdIsRejectedWithItsFieldBeforeAnyRead`, `wellFormedClientReadingIdsAreAccepted`; `SensorReadingHttpBoundaryTests.keyedSubmitIsCreatedThenARepeatReturnsOkWithTheSameStoredReading`, `sameClientReadingIdFromAnotherUserIsASeparateCreatedReading`, `malformedClientReadingIdReturnsUnprocessableEntityWithItsField`; `FirestoreSensorReadingSubmissionRepositoryTests.createIfAbsentCreatesTheReadingAndMarksTheDeviceSyncedInOneTransaction`, `createIfAbsentReturnsTheStoredReadingAndWritesNothingWhenTheIdExists`, `createIfAbsentFailureMapsToPersistenceException`. | M | Fixed |
| SD-2 | Medium | Contract mismatch | `device/DeviceService.java:31,68-71`; `shared/api-contracts/devices.md`; `shared/dto-specs/Devices/RegisterDeviceRequest.md` | The contract showed gateway and external-API registrations returning `201`; the code returns `422` for every source except `FLUTTER_BLE` and `MANUAL_TEST` and rejects any `gatewayId`. | `shared/` changed to match the code: v1 accepts `FLUTTER_BLE` and `MANUAL_TEST` only, `gatewayId` must be `null`, `422` otherwise (with field and message); gateway and external-API examples marked `FUTURE`; the success example is a Band. No code change; pinned by `DeviceRegisterHttpBoundaryTests.gatewayAndExternalSourcesReturnUnprocessableEntity` and `DeviceServiceTests.registerRejectsSourcesOutsideFlutterAndManualTest`. | S | Fixed (documented) |
| SD-3 | Low | Bounded results | `sensor/SensorReadingService.java:57,126-143`; `sensor/SensorDailyAggregator.java:43-45` | Daily means read at most 2,000 readings per type, so at a 10-minute interval the 30-day window covers about 13 days, with no signal to the user. | Effort M: needs one query per Riyadh day or stored daily aggregates (an open domain question). No live Band readings exist yet (Flutter BLE submission is not built); revisit before BLE ships, when it becomes Medium. | M | Accepted |
| SD-4 | Low | Validation / contract | `sensor/SensorReadingController.java:32-44`; `sensor/SensorReadingService.java:85-101` | `GET /sensor-readings` returned an empty list for `from > to`, and Spring's default `400` without `errors` for a malformed `from`, `to` or `limit`; the contract lists `422`. | `from > to` → `422`, field `from`, "From must be on or before to."; a new `SensorReadingExceptionHandler` (scoped to `SensorReadingController`) maps a malformed `from`/`to`/`limit` to `422` with the parameter name, never echoing the value. Contract updated. Tests: `SensorReadingServiceTests.getReadingsRejectsFromAfterToWithTheFromField`, `getReadingsAcceptsEqualFromAndTo`; `SensorReadingHttpBoundaryTests.getReadingsWithFromAfterToReturnsUnprocessableEntityWithFromField`, `malformedFromToAndLimitReturnUnprocessableEntityWithTheParameterName`. | S | Fixed |
| SD-5 | Low | Docs | `sensor/SensorReadingService.java:43-44,206-214` | The `recordedAt` window (at most 5 minutes ahead, 7 days old) was enforced and tested but not documented. | Rule and both messages added to the contract, the DTO spec and the domain. Code unchanged (already pinned by `SensorReadingHttpBoundaryTests.recordedAtOutsideAllowedWindowReturnsUnprocessableEntity`). | S | Fixed (documented) |
| SD-6 | Low | Validation | `device/DeviceService.java:98-108` | `deviceName` accepted control characters and line breaks; the name is shown on the dashboard and copied into every reading. | After trimming, any ISO control character → `422`, field `deviceName`, "Device name must not contain control characters."; contract and DTO spec updated. Surrounding line breaks are still trimmed away; Arabic names are unaffected. Tests: `DeviceServiceTests.registerRejectsControlCharactersInsideTheName`, `registerKeepsNonLatinNamesAndTrimsSurroundingLineBreaks`. | S | Fixed |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.sensor` (Band path): service 33, HTTP boundary 14, daily aggregator 8 | 55 |
| `com.repocare.backend.device`: service 13, register HTTP boundary 5 | 18 |
| `FirestoreSensorReadingReadRepositoryTests` 14, `FirestoreSensorReadingSubmissionRepositoryTests` 5 | 19, plus the device and sensor cases in `FirestoreBoundedReadTests` |

Top missing tests:

1. Two truly concurrent first submissions of the same `clientReadingId` against the Firestore emulator (the
   transaction is unit-tested with mocks and an in-memory store).
2. HTTP-level `GET /devices/{id}` for another user's device returns `404`. This is covered at service level only.
3. `/latest` with two devices of the same type, where one device's readings are older than the 20 newest of the other.

### Known limitations

- **One device per type and source, and no unlink.** A user can have one device per `deviceType` + `connectionSource`,
  and `DELETE /devices/{id}` is contracted but not implemented. A replaced band therefore cannot be registered. The
  duplicate check is read-then-write (accepted in the contract).
- **Band serial not stored.** `RegisterDeviceRequest` has no serial field; the serial reaches the backend only inside
  `clientReadingId`, which is hashed into the reading id and not stored on its own.
- **Duplicate detection is client-keyed.** Readings sent without `clientReadingId` are never de-duplicated. A repeat
  returns the stored reading even if the resent body differs. The Band's `sequence` is `uint16`, so a key repeats only
  after 65,536 results within one boot.
- **`/latest` can miss a device.** For each reading type it looks at the newest 20 readings. A second device whose
  readings are all older than those 20 is left out.
- **Device status.** Every reading sets the device to `SYNCED`. Nothing produces `LOW_BATTERY` yet.
- **Retention and gateway.** Raw readings are kept with no time limit (open in the domain). Gateway ingestion and
  gateway registration are `FUTURE`.
- **No live readings yet.** Flutter BLE submission is not implemented, so production has no Band readings.

---

## Google Health

### Summary

The integration exists only when `REPOCARE_GOOGLE_HEALTH_ENABLED=true`, and it matches
`shared/api-contracts/google-health.md` and `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md`:

- **OAuth.** The OAuth `state` is 32 random bytes. Only its SHA-256 hash is stored, and it is consumed once inside a
  transaction (deleted even when expired; at most 10 minutes, now a hard cap). PKCE uses S256, and the verifier is
  stored encrypted, bound to the user. The scopes are read-only and request offline access.
- **Callback.** The callback never throws. It always redirects with one of the fixed result codes and never puts a
  token or code in the URL. The response has `Cache-Control: no-store` and `Referrer-Policy: no-referrer`.
- **Token storage.** Refresh tokens use AES-256-GCM with a random IV, are bound to `uid:GOOGLE_HEALTH:refresh-token`,
  and are stored with their key id. Old keys stay readable, and a token is re-encrypted with the active key on its next
  refresh. Startup fails if the active key id is unknown or a key is not 32 bytes; a duplicated key id logs an `ERROR`.
  Access tokens are never stored. An undecryptable token is `503`, never a reconnect.
- **Account link.** One Google account can be linked to only one RepoCare user, enforced by a transaction.
  `already_linked` never revokes the grant that the other user shares.
- **Disconnect.** Disconnect revokes the grant (best effort), deletes the token, releases the link, and keeps the
  stored data. A sync running at the same time can no longer write a token back.
- **Sync.** Sync has throttles (an app-open sync is skipped within 15 minutes; a manual sync within 60 seconds gets
  `429` with `Retry-After`), a lease renewed before every chunk, a 200-call budget, a 20-second budget for starting
  work and a 60-second limit inside each chunk. Metrics are worked through one chunk each in turn, with a checkpoint
  after every chunk. Bucket and session replacement is idempotent. A failure in one metric gives `PARTIAL` and does not
  stop the others. Only `invalid_grant` moves the connection to `NEEDS_REAUTH`.
- **Data deletion.** Deletion is separate from disconnect, needs `confirm: true`, runs in batches, can resume, and
  holds the lease; an older sync can no longer write after it.
- **Logging.** Logs contain only the `uid`, reason codes, HTTP status, class names, key ids and counts. They never
  contain tokens, codes, state, keys, health values or the Google user id.

### Findings

| ID | Severity | Area | File:line | Finding | Fix / reason | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| GH-1 | Medium | Reliability / token safety | `sensor/googlehealth/GoogleHealthConnectionService.java:87-95`; `firebase/repository/FirestoreProviderConnectionRepository.java:216-232` | `accessGrant` treated any token-endpoint `401` like a revoked grant: `NEEDS_REAUTH` and the refresh token deleted. Google answers `401 invalid_client` for a wrong or rotated client secret, so one configuration mistake would have deleted every user's token. | Only `invalid_grant` leads to `NEEDS_REAUTH`. Any other token-endpoint error is rethrown as `GoogleHealthApiException`: `502` with the standard body, token and `CONNECTED` kept, logged at WARN with status and error code only (`GoogleHealthHttp` and the controller). Tests: `GoogleHealthConnectionServiceTests.invalidClientFromTheTokenEndpointKeepsTheTokenAndTheConnection`, `anyOtherTokenEndpointClientErrorAlsoKeepsTheToken`, `invalidGrantMovesConnectionToNeedsReauth`; `GoogleHealthClientsTests.invalidClientIsReportedWithItsCodeAndNotRetried`; `GoogleHealthHttpBoundaryTests.tokenEndpointInvalidClientDuringSyncReturns502WithTheStandardBody`; `GoogleHealthSyncServiceTests.revokedGrantStopsSyncAndRequiresReconnect`. | S | Fixed |
| GH-2 | Medium | Security (OAuth account injection) | `sensor/googlehealth/GoogleHealthOAuthService.java:95-180`; `sensor/googlehealth/GoogleHealthController.java:71-82` | The callback links the grant to the `uid` that started the flow; nothing checks that the same app session finishes it. An attacker can send their own `authorizationUrl` to a victim, and if the victim consents, the victim's data syncs into the attacker's account. Needs social engineering and the victim's explicit consent. | Accepted (mitigated) by the team lead: the fix needs a Flutter deep-link change at code freeze, and the attack needs social engineering and victim consent. Verified and pinned: the state lives at most 10 minutes (new hard cap in `GoogleHealthProperties`, configuration can only shorten it), is single use (deleted in the reading transaction, also when expired), and is bound to the starting `uid` (the connection is saved only under that `uid`; the PKCE verifier is encrypted with it). The full two-step design (callback → app deep link with a one-time completion code → authenticated `POST .../connect/complete` with a `uid` check, as `consumeOwned` does for Medtronic) is written in `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` §17 and referenced from the contract. Tests: `GoogleHealthOAuthServiceTests.stateLifetimeIsCappedAtTenMinutesEvenWhenConfiguredLonger`, `stateIsBoundToTheUidThatStartedTheFlowAndOnlyThatUidIsConnected`, `anExpiredStateIsAlsoConsumedSoItCanNeverBeRetried`, `stateIsSingleUse`. | M | Accepted (mitigated) |
| GH-3 | Medium | Reliability / concurrency | `sensor/googlehealth/GoogleHealthSyncService.java:46,122-129,281-290`; `sensor/googlehealth/GoogleHealthHttp.java:19,30-52`; `sensor/googlehealth/GoogleHealthApiClient.java:21`; `sensor/googlehealth/GoogleHealthDataDeletionService.java:60-61` | The 20-second budget was checked only between chunks; one chunk could take minutes (50 pages × 3 attempts, `Retry-After` waits) and outlive the unfenced 2-minute lease, so a deletion could report `DONE` and then see an older sync write the data again. | (1) Time limit inside chunks: `CallCounter` carries a 60-second limit per chunk (`CHUNK_TIME_LIMIT`); no page is requested after it (`TIME_BUDGET_EXHAUSTED`, reported as pending, not failed), and `GoogleHealthHttp` starts no retry or wait that would end after it. (2) Lease renewal: before the first write and before every chunk the sync renews its lease with `ProviderConnectionRepository.renewLease` (a transaction that succeeds only while this owner still holds it) and stops for good otherwise. (3) Write guard: no data, checkpoint, latest-reading or summary write starts with less than 30 s of lease left. 60 + 25 (one call in flight) + 30 = 115 s < 120 s lease. A deletion can take the lease only after it expired or was released, so the older sync's next renewal or write fails and it returns `PARTIAL` without writing. Tests (deletion race): `GoogleHealthSyncServiceTests.deletionThatTookAnExpiredLeaseWinsOverTheOlderSyncStillWaitingOnGoogle`, `syncStopsAtTheNextChunkWhenADeletionTookAndReleasedTheLeaseInBetween`, `healthySyncRenewsItsLeaseBeforeEveryChunkSoADeletionMustWait`; also `chunkTimeLimitIsReportedAsPendingNotFailed`, `everyChunkGetsATimeLimitWellInsideItsRenewedLease`; `GoogleHealthClientsTests.noRetryWaitIsTakenThatWouldEndAfterTheDeadline`, `noNewPageIsRequestedAfterTheChunkTimeLimit`; `FirestoreProviderRepositoriesTests.leaseIsRenewedOnlyByItsCurrentOwnerAndNeverRetakenAfterATakeover`. | M | Fixed |
| GH-4 | Low | Token key handling | `sensor/googlehealth/GoogleHealthTokenCipher.java:56-59,77-101`; `sensor/googlehealth/GoogleHealthConnectionService.java:84-85` | A duplicated key id silently kept the last entry. A token that could not be decrypted (removed key, wrong key under the same id, or no `keyId`, which caused an NPE) gave `500` on every sync. | Every decryption failure is `GoogleHealthTokenKeyUnavailableException` (key id only, never key material): `503` "temporarily unavailable", WARN `category=TOKEN_KEY_UNAVAILABLE keyId=…`, token and `CONNECTED` kept, never `NEEDS_REAUTH`, so restoring the key recovers every user. A key id listed twice logs one `ERROR` naming the id; startup does not fail and the last entry is still used, so the encryption format and the active key are unchanged. Tests: `GoogleHealthTokenCipherTests.unknownMissingOrWrongKeyIsKeyUnavailableCarryingOnlyTheKeyId`, `duplicateKeyIdLogsAnErrorWithTheIdOnlyAndStartsWithTheSameKeysAsBefore`; `GoogleHealthConnectionServiceTests.tokenEncryptedWithARemovedKeyIsUnavailableNotNeedsReauthAndIsKept`, `storedTokenWithoutKeyIdIsUnavailableInsteadOfANullPointer`; `GoogleHealthHttpBoundaryTests.undecryptableTokenDuringSyncReturns503AndLogsOnlyTheKeyId`. | S | Fixed |
| GH-5 | Low | Concurrency | `sensor/googlehealth/GoogleHealthConnectionService.java:53-74,96-100`; `firebase/repository/FirestoreProviderConnectionRepository.java:163-168` | Disconnect does not take the sync lease; a running sync could write a rotated (revoked) refresh token back onto the `DISCONNECTED` record. | `updateRefreshToken` is a transaction that writes only while the stored status is `CONNECTED` (and the `uid` matches). Disconnect still does not wait for the lease (not needed for this fix). Tests: `GoogleHealthConnectionServiceTests.rotatedRefreshTokenIsNotWrittenBackAfterADisconnectDuringTheRefresh`, `rotatedRefreshTokenIsStoredWhileStillConnected`; `FirestoreProviderRepositoriesTests.refreshTokenIsWrittenOnlyWhileTheConnectionIsStillConnected`. | S | Fixed |
| GH-6 | Low | Reliability | `sensor/googlehealth/GoogleHealthSyncService.java:520-533`; `sensor/googlehealth/GoogleHealthApiClient.java:46-59` | A paired device's unreadable `lastSyncTime` threw `DateTimeParseException`, which failed the whole sync with `500`. | `lastSyncTime` is parsed leniently (`null` when unreadable, the device is kept), and `pairedWearables` keeps the previous list on any runtime failure. Tests: `GoogleHealthClientsTests.pairedDeviceWithAnUnreadableLastSyncTimeIsKeptWithoutIt`; `GoogleHealthSyncServiceTests.unreadablePairedDeviceMetadataNeverFailsTheSync`. | S | Fixed |
| GH-7 | Low | Docs | `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md:286-287`; `sensor/googlehealth/GoogleHealthSyncService.java:361-381` | The design said "A Health API `401` → refresh once, retry once"; the code marks the metric `ERROR` until the next sync. Also, the session 1 MR-13 note said `GoogleHealthRepository` has no class; it is the Flutter repository (`mobile-app/lib/features/devices/data/repositories/google_health_repository.dart`). | Design doc §7.4 and §9.4 describe what the code does (no retry; metric `ERROR`; retried from its checkpoint next sync). The MR-13 note in session 1 is corrected. | S | Fixed (documented) |

### Tests

| Area | Test methods |
|------|-------|
| `com.repocare.backend.sensor.googlehealth`: sync 27, clients 16, connection 15, OAuth 14, HTTP boundary 12, data point mapper 10, token cipher 8, data deletion 4 | 106 |
| `HealthDataReadServiceTests` (daily, samples and sessions reads) | 6 |
| Firestore: `FirestoreProviderRepositoriesTests` 8, `FirestoreHealthDataRepositoriesTests` 3, `FirestoreHealthSampleMergeTests` 4, `HealthSampleMergerTests` 20 | 35 |

Top missing tests:

1. Key rotation end to end through `accessGrant`: a token encrypted with an old key is re-encrypted with the active
   key and saved (`needsRotation` is unit-tested; the restore path is covered by
   `tokenEncryptedWithARemovedKeyIsUnavailableNotNeedsReauthAndIsKept`).
2. The deletion race against the Firestore emulator with two real instances (unit-tested with the in-memory
   repository and a controlled clock).

### Known limitations

- **OAuth completion not bound to the app session (GH-2).** Accepted with mitigations; the two-step fix is designed in
  `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` §17.
- **Lease fencing relies on bounded calls and instance clocks.** The write guard assumes one Google call ends within
  the client's 5 s connect + 20 s read timeouts, a Firestore write within the 30 s margin, and instance clocks within
  seconds of each other. Data writes are not themselves conditional on the lease.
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

---

## RI-1 follow-up: AI Chat knowledge-base explanations

`ai/chat/KnowledgeBaseExplanations.java` reads only the knowledge base's `about`, `high` and `low` texts (none of them
mentions the report or a printed range); it never uses the knowledge base's `normal` ("…reference range printed on
your report") or `noDirectionText` sentences. Its own three fixed sentences did: "This result is above / below / within
the reference range **in this report**." (and the Arabic "…المرجع في هذا التقرير"). The chat context
(`ResponseContext.Measurement`) carries no `referenceSource`, and a stored `NONE` rule is turned into `null` exactly
like a legacy record without a rule, so the chat cannot tell a report flag from a built-in band or trusted-fallback
flag. The standard-range sentence would therefore be wrong for report flags, and the change uses the source-neutral
HS-1 style instead: "This result is above / below / within its reference range." (Arabic: "هذه النتيجة أعلى من / أقل
من / ضمن المرجع."). `shared/domain/ai-chat.md` was updated first. Tests:
`KnowledgeBaseAnswerTests.directionSentencesNeverSayTheRangeIsTheReportsBecauseTheFlagMayComeFromAStandardRange`,
`aDirectionWithoutKnowledgeBaseTextGetsTheGenericLocalizedSentence`; the AI Chat suites pass (4,053 tests).

Not changed (outside "only that wording"): `ai/chat/AiChatPromptBuilder.java:131` gives the model the allowed example
"Your sodium is below the reference range in this report.", and the claim-policy tests accept that phrasing. A
generated answer can therefore still say "in this report" for a band or fallback flag. Fixing it means passing
`referenceSource` into the chat context; recommended for the AI Chat follow-up.
