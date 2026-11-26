# Feature Review Before Code Freeze (November 2026)

Technical and quality review of backend features before the code freeze. Each session reviews a group of features
against `shared/` (the source of truth) and `docs/`. AI Chat was reviewed separately in
`docs/AI_CHAT_QUALITY_CHANGES_2026-11.md` and is not repeated here.

## How to read this file

| Session | Date | Features | Status |
|---------|------|----------|--------|
| 1 | 2026-11-25 | Medical Reports, Report Insights, Health Alerts | Done: 23 findings, 18 Fixed (1 documented), 5 Accepted (2 with the logging rule clarified) |
| 2 | 2026-11-25 (review), 2026-11-26 (fixes) | Health Summary, Trends, Sensors and Devices, Google Health | Done: 18 findings, 14 Fixed (3 documented), 4 Accepted (GH-2 mitigated) |
| 3 | 2026-11-25 (review), 2026-11-26 (fixes) | Meal Analysis, Auth and Profile, Cross-cutting | Done: 22 findings, 18 Fixed, 4 Accepted |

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
  says "outside their provided reference ranges"; the same RI-1/HS-1 reasoning may apply. Not changed. *Update
  (2026-11-26, meal-notes branch):* the contract example now says "outside their reference ranges"; the code
  (`report/MedicalReportAlertIntegrationService.abnormalMessage`) already had no "provided", and the two Health Summary
  test fixtures that quoted the old sentence were aligned.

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

---

# Feature Review Before Code Freeze (November 2026), Part 3

Session 3 of 3 of the pre-freeze review. Sessions 1 and 2 are above in this file; this part uses the same structure,
severities and statuses (see "How to read this file" at the top). The session ran in two steps: the
review (2026-11-25, review only, every finding Proposed), then fix session A (2026-11-26) after the team lead's
decisions, in which every finding below was fixed or accepted.

**Finding IDs** in this file: `MA` Meal Analysis, `AP` Auth and Profile, `CC` Cross-cutting (security, errors, logging,
configuration, CI, dependencies, run/deploy docs). These prefixes are not used by sessions 1 and 2.

**Severity**

| Severity | Meaning |
|----------|---------|
| High | Wrong health data stored or shown to the user, or a security/privacy hole. |
| Medium | Contract mismatch, or a reliability/concurrency/cost defect with a user-visible effect. |
| Low | Performance, hygiene, validation hardening, or documentation drift. At most 5 per area. |

**Effort:** S = under half a day with tests, M = one to two days, L = more than two days.

File references are `path:line` at commit `94f5206` (the review), from `backend/src/main/java/com/repocare/backend/`
unless the path says otherwise. Fix descriptions name the classes changed in fix session A.

---

# Session 3 (2026-11-25): Meal Analysis, Auth and Profile, Cross-cutting

Scope: Meal Analysis (upload, `ai/meal` analyzer, parser and review analyzer, storage, contract), Auth and Profile
(Firebase token verification, registration completion, health profile, validation), and cross-cutting concerns:
security filters and CORS, the standard error body, request logging and log content, configuration and env variables,
CI workflows, dependency vulnerabilities, and the README/docs for running and deploying.

Rules applied: `shared/` wins over `docs/`; logs never contain health values, names, tokens, keys or image content
(opaque record ids are allowed in WARN logs, per the session 1 decision MR-12); no secrets in code or docs.

### Findings by severity

| Severity | Findings |
|----------|----------|
| High | CC-1 (health values in WARN logs), CC-2 (Tomcat and Jackson CVEs), AP-1 (implausible profile values produce a wrong Heart Health Score) |
| Medium | MA-1 (no cost/rate limit on meal analysis), MA-2 (image size vs provider limit, to verify), MA-3 (image readability not validated → 500), MA-4 (no provider retry), AP-2 (`null` list element locks the profile), AP-3 (unbounded profile fields) |
| Low | MA-5 to MA-9, AP-4 to AP-6, CC-3 to CC-7 |

### Decisions needed (team lead)

| ID | Decision | Findings |
|----|----------|----------|
| D1 | Approve one set of profile bounds and list rules for registration and profile update (proposal: age 1–120, height 50–250 cm, weight 2–400 kg; list elements non-null and non-blank, no duplicates, at most 20 items of at most 100 characters; `fullName` at most 100 characters; all 422). Needs `shared/dto-specs/authentication/CompleteRegistrationRequest.md` and `shared/dto-specs/profile/UpdateProfileRequest.md` updated first, then the Flutter validators. | AP-1, AP-2, AP-3 |
| D2 | Meal analysis rate limit: the numbers (proposal: 20 per hour and 50 per day per user), where the counter lives (a Firestore document, which works with several instances; in memory works only while Render runs one instance), and adding `429` to `shared/api-contracts/meal-analysis.md`. | MA-1 |
| D3 | After the live check in MA-2: lower the meal image limit to 3.75 MiB (contract change) or downscale on the server (no contract change, more work). | MA-2, MA-3 |
| D4 | Permission to change `ai/AnthropicVisionProvider.java` (under `ai/`, outside this session's `ai/meal` scope) for the retry and the provider-400 mapping. | MA-3, MA-4 |
| D5 | Apply the Tomcat and Jackson version overrides before the freeze; plan the Spring Boot 4.0 upgrade after it. | CC-2, CC-3 |
| D6 | Accept for the freeze: no token-revocation check (AP-4), and idempotent `201` for a repeated `complete-registration` (AP-5, document only). | AP-4, AP-5 |

### Decisions (team lead, 2026-11-26)

| ID | Decision |
|----|----------|
| D1 | Approved: one set of bounds for registration and profile update. Age 1–120, height 50–250 cm, weight 2–400 kg, `fullName` ≤ 100 characters, each list ≤ 20 items of ≤ 100 characters, no null or blank items, no duplicates, all `422` with field errors. Both `shared/` DTO specs updated first. Existing stored data must keep working: null or blank list items are dropped when read, and Health Summary treats a BMI from an out-of-range height or weight as unscorable (BMI input guard only). |
| D2 | Approved: 20 per rolling hour and 50 per rolling day per user, in memory (resets on restart, assumes one instance), checked before any AI call, `429` with the standard error body; `429` added to `shared/api-contracts/meal-analysis.md`; limits configurable. |
| D3 | Approved: decode on the server (unreadable → `400`) and downscale to a 1568 px long edge, re-encoded as JPEG, before the provider call. The 5 MiB upload limit is unchanged, so no contract change for the size. |
| D4 | Approved: `ai/AnthropicVisionProvider.java` and `ai/meal/**` may change; no other file under `ai/**` or `aichat/**`. Retry up to 2 times with backoff on `429`, `529` and `5xx`, honouring `Retry-After`; a provider `400` for the image becomes a `400` for the user. |
| D5 | Approved: `tomcat.version` 10.1.62 and `jackson-bom.version` 2.21.9 (checked: newest patches in their lines, no OSV advisories on 2026-11-26). Spring Boot 4.0 after the freeze. |
| D6 | Approved: AP-4 and AP-5 Accepted. |
| CC-1 | Handle `HttpMessageNotReadableException` (and any other exception whose message can echo request values) in our own code: standard `400` body, log only the class name and the request path. |
| Lows | Fix every Low with effort S that needs no contract change and stays inside this session's scope; accept the others with a reason. |

### Shared contracts and docs changed (fix session A)

| File | Change |
|------|--------|
| `shared/dto-specs/authentication/CompleteRegistrationRequest.md`, `shared/dto-specs/profile/UpdateProfileRequest.md` | One set of bounds (D1), `422` with per-field errors (e.g. `chronicConditions[0]`), and the read rule for stored null or blank list items. |
| `shared/api-contracts/meal-analysis.md` | Server-side decoding (`400` "Meal image could not be read." for an undecodable image, over 50 megapixels, or rejected by the provider); downscaled JPEG copy for analysis; both `413` cases use `errors[0].field = "image"`; Rate Limit section and `429` in Possible Errors. |
| `shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md` | Image readability rule made concrete; rate limit. |
| `docs/API_STRUCTURE.md` | Meal Analysis: decoding, downscaled copy, `429`. |
| `docs/DEPLOYMENT.md`, `docs/LOCAL_DEVELOPMENT.md`, `backend/.env.example` | Both AI keys required at startup (CC-5); meal model, review and limit variables; multipart limits; Medtronic variables and the two local-only switches that must stay off on Render (CC-6). |
| `README.md`, `docs/PROGRESS.md`, `backend/README.md` | Status lines for Meal Analysis, Report Insights and Health Alerts (CC-7). |
| `backend/src/main/resources/application.yml` | `repocare.meal-analysis.rate-limit.*`; `DefaultHandlerExceptionResolver` logger at `ERROR` (CC-1). |
| `backend/pom.xml` | `tomcat.version`, `jackson-bom.version` (CC-2); `com.twelvemonkeys.imageio:imageio-webp` 3.15.3 (WebP decoding for MA-3; JPEG and PNG use the JDK readers). |
| `.github/workflows/backend-ci.yml` | `permissions: contents: read`, `timeout-minutes: 30` (CC-4). |

### Verification (fix session A)

- `./mvnw test` (foreground): **5,854 tests, 0 failures, 0 errors, 2 skipped** (`MealAiLiveTest` and
  `ChatLiveEvalTest`, live tests that are off by default). Before the session, on `5f1a234`: 5,734, 0 failures,
  2 skipped. `clean` could not run because a file under `target/` was locked on the developer machine; the run without
  `clean` recompiled every changed source.
- Resolved runtime versions: `tomcat-embed-core`/`-el`/`-websocket` 10.1.62, `jackson-core`/`jackson-databind` 2.21.9,
  `imageio-webp` 3.15.3 (OSV: no advisories for any of them on 2026-11-26).
- Live check for MA-2 (`MealAiLiveTest`, `MEAL_TEST_MODE=SINGLE`, model `claude-sonnet-4-6`, run once): a synthetic
  3500×2625 JPEG of 4,524,385 bytes (4.31 MiB; base64 about 6.03 MB), sent as uploaded, without the new downscaling.
  The provider **accepted** it and returned a valid reply in 7.4 s (`FAILED`, as expected for a synthetic image).
  The suspected `400` for images between 3.75 and 5 MiB was therefore **not reproduced**. The downscaled JPEG copy
  stays: it keeps the request well under any per-image byte or pixel limit, and it lowers upload time and cost (the
  provider itself resizes images above 1568 px).

---

## Meal Analysis

### Summary

The implementation matches `shared/api-contracts/meal-analysis.md` and the four DTO specs for paths, envelopes and
status codes (`201` completed, `422` with `data` for an analysis that ends `FAILED`, `500` with the standard AI
message for a provider failure, `404` for a missing or foreign meal):

- **Authentication and ownership.** All four endpoints need a token (deny-by-default security; pinned by
  `MealAnalysisHttpTests.allEndpointsRequireAuthentication`). The uid comes only from the token. `find` checks `uid`
  before mapping the document, so a foreign meal and a missing meal both give the same `404`
  (`MealAnalysisHttpTests.anotherOwnerAndMissingIds…`). The storage path is never in a DTO.
- **Input validation.** Exactly one non-empty image; 5 MiB checked on the declared size and again on the bytes
  actually read; the type comes from the file signature (JPEG, PNG, WebP), never from the client's `Content-Type`;
  `mealName` ≤ 200 and `notes` ≤ 2000 characters. All of these run before any AI call or storage write.
- **Prompt injection.** The system prompt treats all text in the image as untrusted. `mealName` and `notes` go to the
  model as JSON-encoded data marked untrusted, and the review prompt treats the draft the same way. The reply is parsed
  strictly: the exact field set, no duplicate keys, no trailing tokens, `riskLevel` must be `UNKNOWN`, `confidence`
  must be `null`, at most 30 foods, names ≤ 200 and summary ≤ 2000 characters, the whole reply ≤ 16,000 characters.
  Injected text can therefore change only the food names and the summary text, never the structure (see Known
  limitations).
- **AI reliability and cost.** Timeouts are 5 s to connect and 30 s to read; `max_tokens` is 2048. The review call is
  off by default and skipped for `FAILED`. Provider response bodies are never kept in exceptions.
- **Storage.** The image is stored only after the analysis returns, at `users/{uid}/meal-images/{mealId}/original`. A
  failed document write is checked first, and the image is removed only if the document really does not exist.
  Delete removes the image, then the document.
- **Logs.** Exception class names and the `HttpStatus`/`AiProviderException.Reason` enum names only. No meal names,
  notes, image bytes or AI text.

There is no Flutter meal screen yet (`mobile-app/lib/features/meals/` holds only `.gitkeep` files), so the feature can
only be demonstrated through the API.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| MA-1 | Medium | Cost control / abuse | `meal/MealAnalysisController.java:45-61`, `meal/MealAnalysisService.java:46-86` | No per-user limit on `POST /api/v1/meals/analyze`. Each request makes one paid vision call (two with `MEAL_AI_REVIEW_ENABLED=true`) and stores one image. Anyone can create a Firebase account (email sign-up is open) and repeat the call without limit. `AiTokenUsageTracker` counts tokens in memory, but nothing reads or reports the totals. | Check a per-uid limit before the AI call and return `429` with a fixed message (D2). Log daily token totals at INFO (counts only). Set a monthly spend limit on the Anthropic workspace as a backstop. | M | **Fixed.** `meal/MealAnalysisRateLimiter`: per uid, 20 per rolling hour and 50 per rolling 24 h (`REPOCARE_MEAL_ANALYSIS_LIMIT_PER_HOUR` / `_PER_DAY`), checked after validation and image decoding and before any AI call; a rejected request is not counted. Over the limit: `429` "Meal analysis limit reached. Please try again later." with `Retry-After` (seconds) and `errors: null`. In memory: resets on restart and is correct only for a single instance (documented in `application.yml`, `.env.example`, `DEPLOYMENT.md`). Token-total logging and the Anthropic workspace spend limit were not part of D2 and stay open as operations tasks. Tests: `MealAnalysisRateLimiterTests` (hour window, day window, rejected calls not counted, per-user, config bounds), `MealAnalysisServiceTests.rateLimitIsCheckedBeforeTheAiCall`, `MealAnalysisHttpTests.overTheLimitReturns429WithRetryAfterAndNoAiCall`. | |
| MA-2 | Medium (to verify) | Reliability (demo-visible) | `meal/MealAnalysisService.java:28`, `ai/AnthropicVisionProvider.java:19,45-50` | The 5 MiB limit applies to the raw bytes, but the image is sent base64-encoded, about 4/3 larger. Anthropic's per-image limit is 5 MB, and its rejection messages appear to measure the base64 data. If so, images of about 3.75–5 MiB pass backend validation, the provider returns `400`, and the user gets `500 "Unable to generate a response…"`. Phone photos are commonly 2–6 MB. **Not verified live in this review.** | First, run `MealAiLiveTest` with a 4.5 MiB JPEG (`MEAL_TEST_IMAGE`). If confirmed, either lower the limit to 3.75 MiB (contract, DTO spec, `docs/API_STRUCTURE.md`) or downscale on the server before sending (D3). When the Flutter screen is built, compress on pick (`image_picker` `maxWidth: 1568`, `imageQuality: 85`). | S / M | **Fixed.** `meal/MealImagePreparer` sends the provider an upright JPEG with a long edge of at most 1568 px, re-encoded at quality 0.85 (then 0.7, 0.5 if needed) and never above 3,750,000 bytes, so the base64 data stays at or under 5,000,000 characters. The stored image is still the original upload; the 5 MiB upload limit is unchanged. EXIF orientation is applied first, because re-encoding drops EXIF (`meal/JpegExifOrientation`). Live check: the provider accepted a 4.31 MiB JPEG sent as uploaded, so the suspected `400` was not reproduced; the downscaling stays as a safeguard (see Verification). Tests: `MealImagePreparerTests.incompressibleImageNearTheUploadLimitStaysUnderTheProviderLimit` (a 4.47 MiB PNG whose raw base64 would exceed 5 MB), `largeImageIsDownscaledToA1568PixelLongEdge`, `exifOrientationIsAppliedBeforeReEncoding`, `malformedExifIsIgnored`, `MealAnalysisServiceTests.largeUploadIsSentDownscaledButStoredAsUploaded`. | |
| MA-3 | Medium | Contract / validation | `meal/MealAnalysisService.java:132-144`; `shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md` (Validation Rules: "Image readability") | Only the first bytes are checked. A truncated or corrupt image with a valid signature, or one beyond the provider's pixel limit (8000 px per side), passes validation. The provider rejects it (`INVALID_REQUEST`), and the client gets `500` for its own bad input. The DTO spec says readability is validated. | Read the image header before the AI call (PNG `IHDR`, JPEG `SOFn`, WebP `VP8`/`VP8L`/`VP8X`; no full decode needed). Unreadable → `400` `errors[0] = {field: "image", message: "Meal image could not be read."}`. Too many pixels → `400`, or downscale (D3). Map a provider `400` to the same response (D4). | S–M | **Fixed.** Every upload is decoded with ImageIO before the rate limit and the AI call (WebP through the TwelveMonkeys reader). The header size is checked first (at most 50 megapixels), and the decoder subsamples, so memory stays bounded. An undecodable image → `400` `errors[0] = {field: "image", message: "Meal image could not be read."}`; nothing is stored and no limit is used. A provider `400` whose error names the image becomes `ai/meal/ImageRejectedByProviderException` and gets the same `400` (D4). Tests: `MealImagePreparerTests.unreadableImagesWithAValidSignatureAreRejectedWith400` (JPEG garbage, truncated JPEG header, truncated PNG, `RIFF…WEBP` garbage, PNG claiming 8000×8000), `jpegPngAndWebpAreDecodedAndSentAsJpeg`, `MealAnalysisServiceTests.corruptImageWithAValidSignatureIsRejectedBeforeAnyAiCallOrLimitUse`, `MealAnalysisHttpTests.corruptImageWithValidSignatureReturns400BeforeTheLimitAndAi`, `providerRejectingTheImageReturns400NotTheAi500`. | |
| MA-4 | Medium | Reliability | `ai/AnthropicVisionProvider.java:64-86`, `ai/AnthropicVisionConfiguration.java:27-33` | No retry. One `429`, `529` (overloaded) or `5xx` from the provider, or one connect failure, becomes a `500` for the user. The chat provider does retry (`AnthropicProviderException.attemptCount`). With review enabled, a failure of the second call discards the first, already-paid result. | One retry with jittered backoff for `429`/`5xx`/`529` and connect failures, honouring `retry-after`, with a total time budget (e.g. 45 s). Never retry a read timeout (cost). The file is under `ai/` (D4). | S | **Fixed.** `ai/AnthropicVisionProvider` retries up to 2 times (3 attempts) on `429`, `529` and other `5xx`: backoff 1 s then 2 s plus up to 250 ms jitter, or the `Retry-After` seconds when present. A `Retry-After` above 10 s, or a wait that would pass a 45 s total budget, ends the retries. Read timeouts and connection failures are not retried (D4 named statuses only; a timed-out request may still be billed). Each retry is logged at WARN with the status code only. A `400` or `413` whose provider error message names the image → `ImageRejectedByProviderException` (only that fact is read; the text is never kept or logged); other `4xx` keep their mapping. With review enabled, a failed second call still discards the first result (unchanged). Tests: `AnthropicVisionProviderTests` (16 methods, 20 cases: success and usage, retry then success for 429/500/503/529, `Retry-After` honoured, unparseable `Retry-After`, give-up after 2 retries, cap, budget, 401/403 not retried, image rejection, other 400, unreadable 400 body, read timeout, `stop_reason`, missing text block, interrupt during backoff). | |
| MA-5 | Low | Correctness | `ai/meal/MealAiResponseParser.java:57-67` | `estimatedCalories` has no upper bound: any `int` up to 2,147,483,647 is stored and shown. | Above a plausible ceiling for one photo (e.g. 10,000 kcal), store `null` (or reject with `INVALID_CALORIES`). | S | **Fixed.** `ai/meal/MealAiResponseParser`: an estimate above 10,000 kcal is stored as `null` (contract allows `null`); the analysis still completes. Test: `MealAiResponseParserTest.implausibleCalorieEstimateIsStoredAsNull`. | |
| MA-6 | Low | Error codes | `meal/FirebaseMealStore.java:86-95` | `find` rejects only `/`. Ids such as `__x__`, or ids over 1,500 bytes, reach Firestore, which rejects them → `MealStorageException` → `500` instead of `404`. Reports, alerts, chat and devices use `FirestoreDocumentIds.isDirectDocumentId`, but that helper is package-private in `firebase.repository`. | Apply the same rule (make the helper public, or move it to a shared package) and return empty for invalid ids. | S | **Fixed.** `FirestoreDocumentIds.isDirectDocumentId` is now public and `FirebaseMealStore.find` uses it, so reserved, dotted, blank or overlong ids are `404` without a Firestore call. Test: `FirebaseMealStoreTests.idsThatCannotNameADocumentAreNotFoundWithoutReadingFirestore`. | |
| MA-7 | Low | Robustness | `meal/FirebaseMealStore.java:103-116` | `toResponse` assumes every field exists. A document without `status`, `detectedFoods` or `createdAt` throws a `NullPointerException`, so one bad document makes `GET /api/v1/meals` fail with `500` for that user. Only the backend writes these documents today, but the planned schema change will leave old and new shapes side by side. | Map defensively. Skip the document with a WARN that carries only the `mealId`, or use documented defaults. Add a test with a partial document. | S | **Fixed.** `FirebaseMealStore` maps defensively: a document without `status` or `createdAt`, with an unknown status, a malformed food entry or a wrong field type is skipped in the history and is `404` by id, with one WARN carrying only the `mealId`. A missing `detectedFoods` is an empty list and a missing `updatedAt` uses `createdAt`. Tests: `FirebaseMealStoreTests.partialDocumentsAreSkippedInHistoryInsteadOfFailingIt`, `partialDocumentByIdIsNotFound`. | |
| MA-8 | Low | Error body | `common/exception/GlobalExceptionHandler.java:136-142`, `meal/MealAnalysisService.java:113-130` | Two different `413` bodies. 5–6 MB gives `"Validation failed."` with `errors[0].field = "image"`. Above the 6 MB multipart limit gives `"Uploaded file exceeds the maximum allowed size."` with `errors: null`. | Document both in the contract, or return the meal body for `MaxUploadSizeExceededException` on `/meals/analyze` (as `handleMalformedUpload` already does per path). | S | **Fixed** (no contract change). On `POST /api/v1/meals/analyze`, `MaxUploadSizeExceededException` now returns the same body as the service's 5 MiB check: `413` "Validation failed." with `errors[0] = {field: "image", message: "Meal image exceeds 5 MiB."}`. Other uploads keep the generic `413` body. Tests: `UploadLimitResponseTests`. | |
| MA-9 | Low | Observability | `meal/MealAnalysisService.java:73-84`, `meal/MealAnalysisController.java:90-99` | Storage failures and failed upload cleanups are logged without the `mealId`, so an orphaned image cannot be traced from the logs. | Add the `mealId` (an opaque id, which the logging rule allows) to both WARN lines. | S | **Fixed.** `MealAnalysisService` logs image-upload, document-write and cleanup failures at WARN with the `mealId` and the exception class name. Test: `MealAnalysisServiceTests.storageFailureLogsTheMealIdOnly`. | |

### Tests

| Area | Review (test methods) | After fix session A (test methods) |
|------|-------|-------|
| `com.repocare.backend.meal`: `MealAnalysisServiceTests`, `MealAnalysisHttpTests`, `FirebaseMealStoreTests`, `MealImagePreparerTests`, `MealAnalysisRateLimiterTests` | 13 (6, 5, 2, –, –) | 33 (10, 8, 5, 6, 4) |
| `com.repocare.backend.ai.meal` (`MealAiAnalyzerTest`, `MealAiContextTest`, `MealAiResponseParserTest`, `ReviewedMealAiAnalyzerTest`) | 17 (5, 2, 6, 4) | 18 (5, 2, 7, 4) |
| `ai/AnthropicVisionProviderTests` | **0** | 16 (20 cases) |
| `ai/MealAiLiveTest` (live provider; off by default) | 1 | 1 |
| **Total** | **30**, plus 1 live test | **67**, plus 1 live test |

Review counts are test methods (`@Test`/`@ParameterizedTest`) counted in the source at the review. A parameterized
method counts once.

Top missing tests (items 1–4 at the review are now covered: `AnthropicVisionProviderTests`, the live check in
Verification, `FirebaseMealStoreTests` with mocks for MA-6/MA-7, `MealImagePreparerTests` for truncated and spoofed
bodies):

1. `FirebaseMealStore` save/list/delete round trip against the Firestore emulator (mocks only today).
2. `Accept-Language: ar` at the HTTP boundary, choosing the Arabic summary prompt (service-level only today).
3. A CMYK JPEG upload (the JDK reader cannot decode it, so it is rejected as unreadable; phone cameras do not produce
   CMYK, so this is accepted).

### Known limitations

- Analysis is synchronous on the request thread: up to about 35 s, or about 70 s with review, per request; with MA-4
  retries, at most about 45 s more per provider call. There is no `PROCESSING` state (contract decision).
- The meal rate limit (MA-1) is in memory: it resets on every deploy or restart and is per instance. Scaling out needs
  a shared counter first.
- Undecodable images are rejected, including CMYK JPEGs, which the JDK reader cannot decode (phone cameras do not
  produce them).
- Prompt injection: text in the image can still shape food names and the free-text `nutritionSummary` (for example a
  phone number or a health claim). The structure, the enums and the lengths are enforced; the content is not filtered.
- `confidence` is always `null` (contract); calories are approximate. *Update (meal notes, 2026-11-26):* `riskLevel` is
  now `ATTENTION` / `NO_ATTENTION` / `UNKNOWN`, decided by the backend from the meal notes (see below).
- `GET /api/v1/meals` has no pagination (contract) and reads all of the user's meal documents, sorted in Java.
- Meal images are kept until the user deletes the meal; there is no retention policy and no account-deletion
  cleanup.
- A blank `mealName` is stored as sent (not trimmed or nulled).
- No Flutter meal screen. *Update (meal notes, 2026-11-26):* AI Chat now reads the user's recent meals (see below).

### Notes for the planned follow-up (food categories and backend meal notes)

*Update (2026-11-26, branch `feat/meal-notes`): all six points are **resolved**; see "Meal notes follow-up" below. The
original notes are kept for the record.*

Not a design; these are the parts of the current code that will make that change harder:

1. **The API DTO reuses the AI types.** `meal/dto/MealAnalysisResponse.java:10-14` exposes `MealAiResult.Status`,
   `MealAiResult.DetectedFood` and `MealAiResult.RiskLevel` directly. Adding a `category` to `DetectedFood` changes
   the AI parser contract and the public API in one step. Introduce API-owned DTOs first.
2. **The schema is enforced in three places that must change together.** The system prompt
   (`ai/meal/MealAiPromptBuilder.java:63-96`), the review prompt (`ai/meal/ReviewedMealAiAnalyzer.java:72-97`) and
   the parser's exact field set (`ai/meal/MealAiResponseParser.java:34-36,78`). Any mismatch makes every analysis
   fail with `INVALID_FIELDS` → `500`.
3. **`notes` is not stored.** It is accepted, length-checked and sent to the AI, but `FirebaseMealStore.save`
   (`meal/FirebaseMealStore.java:55-74`) writes from the response record, which has no notes field. Backend notes
   need a Firestore field, a DTO field and a contract change. Also decide whether notes stay AI input (part of the
   prompt-injection surface) or become stored only.
4. **The document mapping is strict** (MA-7). Old documents without the new fields will break the history list
   unless the mapping tolerates missing fields. *Update (fix session A):* the mapping now skips an unreadable document
   instead of failing the list, and defaults a missing `detectedFoods` or `updatedAt`; any new required field still
   needs a default, or old documents will be skipped.
5. **There is no update path.** Documents are written once with `create`. Editing notes needs a new endpoint, an
   ownership check and an `updatedAt` rule.
6. **The analyzers are built with `new`** in `meal/MealAnalysisService.java:41-42` rather than injected, so new
   category logic cannot be swapped or mocked on its own. The `mealName`/`notes` length rules are duplicated in
   `meal/MealAnalysisService.java:49-50` and `ai/meal/MealAiAnalyzer.java:40-41`. *Update (fix session A):* the image
   preparer and the rate limiter are injected; the analyzers are still built with `new`.

### Meal notes follow-up (2026-11-26, branch `feat/meal-notes`)

The vision model now returns one `category` per food from a fixed list of 21 values (unknown, invalid or missing →
`OTHER`); it no longer returns `riskLevel`. The backend decides meal notes deterministically from the approved table
`shared/domain/meal-notes.md` (v2: 9 rows, approved by Ameer on 2026-11-26) and the user's newest `COMPLETED` value per
biomarker (at most 20 reports, evidence order). Notes are stored as keys at analysis time and rendered per request
language; `riskLevel` is `ATTENTION` (≥ 1 `LIMIT` note), `NO_ATTENTION` or `UNKNOWN`. AI Chat answers meal questions from the stored
keys with the same wording, without a provider call. Contract first: `shared/api-contracts/meal-analysis.md`, the
`Meal-Analysis` DTO specs (new `MealNoteResponse.md`), `shared/domain/ai-chat.md` (Meals), `shared/README.md`,
`docs/FIREBASE_STRUCTURE.md`, `docs/API_STRUCTURE.md`.

| Point | Status | Resolution |
|-------|--------|------------|
| 1. API DTO reuses the AI types | **Resolved** | `meal/dto` owns `MealAnalysisResponse`, `DetectedFoodResponse` (`category` as a string), `MealNoteResponse`, `MealAnalysisStatus` and `MealRiskLevel`. The store works on an internal `meal/MealRecord`; `meal/MealResponses` maps it to the API. `ai/meal/MealAiResult` is internal to the AI layer and no longer has a `RiskLevel`. |
| 2. Schema enforced in three places | **Resolved** | System prompt (`MealAiPromptBuilder`: category list, Saudi/Gulf examples, schema with `category`, no `riskLevel`), review prompt (`ReviewedMealAiAnalyzer`: checks categories, same schema) and parser (`MealAiResponseParser`: `{name, category, confidence}`, a food without `category` tolerated as `OTHER`) changed together. Tests: `MealAiAnalyzerTest.systemPromptSchemaMatchesTheParser` parses the prompt's own JSON example in both languages; `ReviewedMealAiAnalyzerTest` checks the draft's category in the review data and that the reviewed reply decides it; `MealAiResponseParserTest` covers valid, unknown, invalid, missing and lower-case categories, every enum value, and a reply that still carries `riskLevel` (`INVALID_FIELDS`). |
| 3. `notes` not stored | **Resolved** | Backend meal notes are stored (`mealNotes`: key, biomarker, flag, reportId, reportDate, standardRange; `mealNotesVersion`; `mealNotesStatus`) with DTO and contract changes. The user's free-text `notes` stays AI input only (untrusted, JSON-encoded) and is not stored; the contract now says so. It cannot create a meal note: notes come only from the category enum and report flags. |
| 4. Strict document mapping | **Resolved** | `FirebaseMealStore` treats every new field as optional: no `category` → `null`, no `mealNotesStatus` → no notes (`NO_ATTENTION`, or `UNKNOWN` when `FAILED`), a malformed note entry is dropped on its own with one WARN carrying the `mealId`. A stored key no longer in the table is left out. Tests: `FirebaseMealStoreTests.oldDocumentsWithoutCategoriesOrNotesHaveNullCategoriesAndNoNotes`, `savedFieldsReadBackAsTheSameMeal`, `malformedNoteEntryIsLeftOutAlone`. |
| 5. No update path | **Resolved (by design)** | Notes are decided once at analysis time and never edited, so no update endpoint is needed; `updatedAt` equals `createdAt`. Documented in the contract (Update Behavior). |
| 6. Analyzers built with `new`; duplicated length rules | **Resolved** | `meal/MealAiConfiguration` provides `MealAiAnalyzer` and `ReviewedMealAiAnalyzer` beans (the reviewed one reuses the first) and `MealAnalysisService` receives them and `meal/notes/MealNotesService` injected. The 200/2000 limits live once in `ai/meal/MealInputLimits`. Test: `MealAnalysisServiceTests.analyzersAreInjectedSoTheyCanBeReplaced`. |

Other properties kept: the rate limit, decoding/downscaling and provider retries are unchanged and their tests pass. A
report-read failure while deciding notes keeps the paid analysis with `riskLevel` `UNKNOWN` and logs
`Meal notes unavailable mealId=… <exception class>` at WARN. Logs never contain food names, categories, note keys,
note text or health values. No Firestore index was added: notes reuse the report list read, and chat reuses the meals
list query (`whereEqualTo("uid")`) and filters the last 7 days / 10 meals in memory.

**Table review (Ameer, 2026-11-26) → table v2.**

| Item | Decision and change |
|------|---------------------|
| Row 3 `DATES_GLUCOSE` | Source changed to the Saudi Food and Drug Authority: "SFDA Advises to Wash Dates Well Before Eating" (https://www.sfda.gov.sa/en/news/sfda-advises-wash-dates-well-eating, 2022-04-20), which says dates "should be consumed in a reasonable way to avoid high blood sugar" (fetched 2026-11-26). New wording, which does not imply the user has diabetes: "Dates are naturally rich in sugar. The Saudi Food and Drug Authority advises eating them in moderate amounts." / «التمر غني بالسكر الطبيعي، وتنصح الهيئة العامة للغذاء والدواء بتناوله بكميات معتدلة.» |
| Row 10 `IRON_FOODS_HEMOGLOBIN` | **Deleted.** The MOH Dietary Guidelines PDF (English, 32 pages, text extracted on 2026-11-26) mentions iron once, in a study finding (p. 13: "the intake of calcium and iron were lower than the reference dietary intake"). It names "meat and beans" only as "the most important sources of protein" (p. 22), and fish, legumes, poultry and lean meat only in general variety and unsaturated-fat advice (pp. 23, 25). It never lists them as iron sources. Hemoglobin is no longer a table biomarker; a stored v1 note with this key is left out on read. |
| `kind` | Every row is `LIMIT` or `POSITIVE` (rows 5, 6, 9 are `POSITIVE`) and `MealNoteResponse` has `kind`. `riskLevel` is `ATTENTION` only with at least one `LIMIT` note; `NO_NOTES` is renamed `NO_ATTENTION` (no `LIMIT` note, `POSITIVE` notes still shown). The kind is read from the current table, not stored. |
| Evidence window | A report value is used only when the report's effective date is inside the Health Summary 24-month window (`EvidenceReports.inWindow`, `EVIDENCE_WINDOW_MONTHS`). AI Chat has no window of its own; it consumes this one through the Health Summary context. |
| Status | "Approved by Ameer, 2026-11-26", table version `v2`. CI now also runs on changes to `shared/domain/meal-notes.md`, so the parity test guards the shared table. |

**Known limitation: chat meal read is not bounded in Firestore.** `MealChatReader.recentMeals` reuses the meals list
query (`whereEqualTo("uid", uid)`, no `orderBy`, no `limit`) and keeps the COMPLETED meals of the last 7 days (at most
10) in memory, so it reads every meal document of the user on each meal question. Proper fix: a composite index on
`mealAnalyses` (`uid` ASC, `createdAt` DESC), then `whereEqualTo("uid", uid).orderBy("createdAt", DESC)` with a
`createdAt` lower bound and `limit(10)`. Not done: no new composite index before the freeze. Also documented in
`docs/FIREBASE_STRUCTURE.md` (`mealAnalyses`).

Tests added or changed for this follow-up: `meal/notes/MealNotesEvaluatorTests` (every row, category and condition:
match; normal, null or opposite flag, and every other category: no match; condition order; table order),
`MealNoteRendererTests` (EN and AR wording, standard-range wording, outdated keys, wording limits and the chat safety
checks on every possible note), `MealNotesServiceTests` (newest value wins, evidence order, ownership and status,
aliases, 20-report bound, no read without a table category), `MealNotesTableParityTest` (Java table equals the shared
table), `meal/MealChatReaderTests`, `ai/chat/MealChatAnswersTests`, `aichat/MealChatAnswerTests`,
`ai/context/MealContextRetrievalTests`, and new cases in `MealAnalysisServiceTests` (no-report user, report without
flags, report-read failure, stored notes on GET in EN and AR) and `MealAnalysisHttpTests`.

---

## Auth and Profile

### Summary

`GET /api/v1/auth/me`, `POST /api/v1/auth/complete-registration`, `GET /api/v1/profile` and `PUT /api/v1/profile`
match `shared/api-contracts/authentication.md`, `shared/api-contracts/profile.md` and their DTO specs for paths,
messages, status codes and response shapes:

- **Token verification.** `FirebaseAuthenticationFilter` accepts only `Bearer <token>` with one token and verifies it
  with the Firebase Admin SDK `verifyIdToken`. A malformed header or an invalid token → `401` with the standard body;
  nothing about the token is logged. The uid comes only from the verified token: a `uid` in the request body is
  ignored (`AuthControllerIntegrationTests.completeRegistrationUsesAuthenticatedPrincipalUidInsteadOfRequestBody`).
- **Registration completion.** One batch: a merge of `users/{uid}` (keeps `photoUrl`, an existing `createdAt` and
  the embedded FCM registrations) and a set of `healthProfiles/{uid}`. A second call on a completed account writes
  nothing.
- **Profile.** Read and update need a completed registration (otherwise `404 "Profile not found."`). The update
  merges the user document (FCM registrations survive) and keeps omitted lists. No Firestore internals are exposed.

The findings concern the input rules, which feed the Heart Health Score, report demographics and AI Chat context.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| AP-1 | High | Data correctness (health score) | `profile/dto/UpdateProfileRequest.java:15-29`, `auth/dto/CompleteRegistrationRequest.java:15-30`, `healthsummary/score/HeartHealthScoreCalculator.java:42-48` | Profile update accepts any positive age, height and weight; registration requires age 1–120, height > 30 cm and weight > 1 kg. A user who enters height `1.75` (metres) on the edit page gets BMI ≈ 228,571. That falls in the "BMI ≥ 40" band (0 points) and lowers the Heart Health Score and Overall Status on the dashboard. The code matches each spec (`UpdateProfileRequest.md`: "greater than zero"); the two `shared/` specs disagree. Flutter's edit page also checks only `> 0`. | One set of plausible bounds for both endpoints, `422` per field (D1). Update both DTO specs in `shared/` first, then the Flutter validators. | S (+ shared and Flutter) | **Fixed.** `CompleteRegistrationRequest` and `UpdateProfileRequest` share the D1 bounds (age 1–120, height 50–250 cm, weight 2–400 kg, inclusive) → `422` with the field. Height `1.75` is now rejected. For profiles already stored outside the bounds, `HeartHealthScoreCalculator.bmi` (input guard only) returns `null`, so BMI is `MISSING_PROFILE_DATA` ("height/weight is missing or invalid" in `shared/domain/health-summary.md`) and never scored or used as Overall Status evidence. Tests: `ProfileBoundsValidationTests` (every bound and the value just past it, on both endpoints), `HeartHealthScoreCalculatorTests.heightOrWeightOutsideProfileBoundsIsNotScored`, `heightAndWeightOnTheProfileBoundsAreStillUsed`. | |
| AP-2 | Medium | Data correctness / availability | `auth/dto/CompleteRegistrationRequest.java:32-34`, `profile/dto/UpdateProfileRequest.java:31-41`, `common/validation/NoDuplicateValuesValidator.java:12-24`, `firebase/repository/FirestoreHealthProfileRepository.java:143-153`, `profile/ProfileService.java:38,62` | A list containing `null` (e.g. `"allergies": [null]`, or `"chronicConditions": [null]` at registration) passes validation and is stored. Every later read rejects it. `GET` and `PUT /api/v1/profile` both read the document first and return `500`, so the user cannot repair it through the API. Health Summary and AI Chat profile context fail as well. Registration lists have no element rules at all, not even the duplicate check that the update spec requires. | Reject `null`/blank elements with `422` (e.g. `List<@NotBlank String>` on both DTOs) and add `@NoDuplicateValues` to registration (D1). Optionally let the reader skip invalid elements with a WARN carrying only the uid, so existing bad data can be repaired. | S | **Fixed.** List items are `@NotBlank` on both DTOs (null, empty and blank → `422` with e.g. `allergies[0]`), and registration now also rejects duplicates. `FirestoreHealthProfileRepository` drops stored null or blank items when reading (one WARN with the uid and the count only), so an affected profile can be read and repaired. Non-string items still fail closed. Tests: `ProfileBoundsValidationTests` (null, empty and blank items, duplicates, profile-only lists), `FirestoreHealthProfileRepositoryTests.storedNullOrBlankListItemsAreDroppedSoTheProfileStaysReadable`, `malformedProfileElementsFailClosed`. | |
| AP-3 | Medium | Input limits / cost | `auth/dto/CompleteRegistrationRequest.java:12-34`, `profile/dto/UpdateProfileRequest.java:12-41`, `ai/context/PersonalContextRetrievalService.java:426-441` | There is no maximum length for `fullName`, list sizes or list elements, and JSON bodies have no size cap (only multipart is limited). The profile lists are copied into every AI Chat profile context, so an oversized list inflates every chat prompt (cost). A document near Firestore's 1 MiB limit makes writes fail with `500`. | `@Size` limits → `422` (D1), recorded in both DTO specs. | S | **Fixed.** `fullName` ≤ 100 characters; each list ≤ 20 items of ≤ 100 characters, on both endpoints → `422`. A JSON body size cap was not part of D1 and is not added. Tests: `ProfileBoundsValidationTests` (100/101 characters, 20/21 items, 100/101-character items). | |
| AP-4 | Low | Security | `security/FirebaseAdminTokenVerifier.java:22` | No revocation check: after a password reset or an account disable, existing ID tokens keep working until they expire (up to 1 hour). Already documented as deferred (`backend/README.md:58`). | Accept for the freeze (D6), or use `verifyIdToken(token, true)` later, at the cost of one Auth lookup per request. | S | **Accepted** (D6). Tokens expire within an hour, and checking revocation costs one Firebase Auth lookup per request. Already recorded as deferred in `backend/README.md`. | |
| AP-5 | Low | Contract | `auth/AuthService.java:46-48` | A repeated `complete-registration` on a completed account returns `201 "Registration completed successfully."` and silently ignores the new body. The contract does not describe this case. | Document the idempotent behaviour in `shared/api-contracts/authentication.md` (D6). | S | **Accepted** (D6). A repeated call writes nothing and returns the same `201`; the app calls it once, at the end of onboarding. Pinned by `AuthControllerIntegrationTests.completeRegistrationDoesNotWriteWhenAlreadyComplete`. | |
| AP-6 | Low | Data freshness | `auth/AuthService.java:55-62`, `auth/AuthService.java:79-88` | The email is stored once, at registration. After an email change in Firebase Auth, `/auth/me` and `/profile` still return the stored address. | Refresh `email` from the verified token on registration and profile update, or prefer the token's email in responses. | S | **Accepted.** The app has no change-email flow (no `updateEmail`/`verifyBeforeUpdateEmail` in `mobile-app/lib`), and "stored identity first, token as fallback" is the tested design (`AuthControllerIntegrationTests.meReturnsExistingUserDocumentThroughApiDto`, `ProfileControllerIntegrationTests.profileReturnsCombinedUserAndHealthProfileDto`). Revisit when email change is added. | |

### Tests

| Area | Review | After fix session A |
|------|-------|-------|
| `AuthControllerIntegrationTests` (`/auth/me`, `complete-registration`: 401, uid source, document shapes, partial notification-only user, invalid body, already complete) | 14 | 14 |
| `ProfileControllerIntegrationTests` 13, `ProfileControllerTests` 2 | 15 | 15 |
| `ProfileBoundsValidationTests` (every D1 bound on both endpoints; 52 cases) | – | 3 |
| Firestore: `FirestoreUserRepositoryTests` 3, `FirestoreHealthProfileRepositoryTests` 5 → 6, `FirestoreProfileUpdateRepositoryTests` 2, `FirestoreRegistrationCompletionRepositoryTests` 2 | 12 | 13 |
| `HeartHealthScoreCalculatorTests` (BMI input guard only) | – | +2 |
| **Total** | **41** | **47** |

Top missing test (items 1–3 at the review are covered by `ProfileBoundsValidationTests`):

1. An expired or wrong-project token through the real `FirebaseAdminTokenVerifier` → `401` (only a mocked verifier is
   tested).

### Known limitations

- Email verification is not required for any endpoint (the authentication contract lists it as future).
- There is no account-deletion endpoint, so the user's Firestore and Storage data are not removed when a Firebase
  account is deleted (future endpoint in the contract).
- Two concurrent `complete-registration` calls both write; the last write wins, which is harmless because both carry
  the same user's data.

---

## Cross-cutting

### Summary

- **Security filters.** Stateless; CSRF, HTTP Basic, form login and logout are off (no cookies are used). The rule is
  deny-by-default (`security/SecurityConfig.java:46-54`). Only three requests are public: the error dispatch,
  `/actuator/health`, and the Google Health OAuth callback. Any new controller is therefore protected automatically.
  The Firebase filter runs only inside the security chain (its servlet registration is disabled), and Spring
  Security's default response headers are kept.
- **CORS.** None is configured, so a browser on another origin cannot call the API (its preflight gets `401`). This is
  correct for the mobile app and means Flutter web is not a supported client.
- **Error body.** Exception handlers, the `401` entry point, the `403` handler and `RepoCareErrorController` all
  return `{success, message, data, errors, timestamp}`. `5xx` messages are fixed strings, and exception messages,
  paths and stack traces are never returned.
- **Request logging.** One line per request: method, path without the query string, status and duration, with
  `[requestId, uid]` from the MDC. No headers (other than `X-Request-Id`) and no bodies are read. An unhandled
  exception's stack trace is logged exactly once. Application log lines use class names, enum names and opaque ids.
  The exception is CC-1, which comes from a Spring framework logger.
- **Configuration and secrets.** `backend/.env` is optional, is not loaded under the `test` profile, and is ignored by
  Git and Docker. Credentials errors never echo the file path or its content. A scan of tracked files and Git history
  found no keys or credential files; the only matches are generated test fixtures. `backend/README.md:71-76` names
  the Firebase project and the Document AI processor id; these are identifiers, not secrets.
- **CI.** Backend tests run on every push and pull request touching `backend/**`, and the Docker build on Render runs
  them again.

### Endpoints and authentication

Every endpoint needs `Authorization: Bearer <Firebase ID Token>` except the three marked **Public**. Each public one is
intentional, and none is unintentionally public.

| Group | Method and path (`/api/v1` prefix unless shown) | Auth | Notes |
|-------|--------------------------------------------------|------|-------|
| Health check | `GET /actuator/health`, `/actuator/health/**` | **Public** | Intentional (Render health check). Only `health` is exposed; `show-details: never`. |
| Error dispatch | `/error` | **Public** for container error dispatches only | A direct client request to `/error` still needs a token. |
| Google Health | `GET /devices/google-health/callback` | **Public** | Intentional: Google redirects the browser without a Firebase token; the single-use, hashed OAuth state authenticates it. Exists only when `REPOCARE_GOOGLE_HEALTH_ENABLED=true`. |
| Google Health | `POST /devices/google-health/connect`, `GET …/status`, `DELETE …/connection`, `POST …/sync`, `DELETE …/data`; `GET /sensor-readings/daily`, `/samples`, `/sessions` | Token | Only when Google Health is enabled. |
| Auth | `GET /auth/me`, `POST /auth/complete-registration` | Token | |
| Profile | `GET /profile`, `PUT /profile` | Token | |
| Medical Reports | `POST /reports`, `GET /reports`, `GET /reports/{reportId}`, `GET /reports/{reportId}/file`, `POST /reports/{reportId}/retry`, `DELETE /reports/{reportId}` | Token | |
| Report Insights | `GET /reports/{reportId}/insight` | Token | |
| Health Summary | `GET /health-summary` | Token | |
| Alerts | `GET /alerts`, `PATCH /alerts/{alertId}/status` | Token | |
| Notifications | `PUT /notifications/registration`, `DELETE /notifications/registration/{installationId}` | Token | |
| Meal Analysis | `POST /meals/analyze`, `GET /meals`, `GET /meals/{mealId}`, `DELETE /meals/{mealId}` | Token | |
| Devices | `GET /devices`, `GET /devices/{deviceId}`, `POST /devices/register` | Token | |
| Sensor Readings | `GET /sensor-readings`, `GET /sensor-readings/latest`, `POST /sensor-readings` | Token | |
| Medtronic | `POST /devices/medtronic/sync`, `GET …/glucose/latest`, `GET …/glucose`, `POST …/connect`, `GET …/status`, `DELETE …/connection` | Token | Only when `REPOCARE_MEDTRONIC_ENABLED=true`. |
| Medtronic (dev only) | `POST /devices/medtronic/connect/complete` | Token | Also needs `REPOCARE_MEDTRONIC_MANUAL_COMPLETION_ENABLED=true`; must stay off on shared deployments (CC-6). |
| AI Chat | `POST /ai-chat/sessions`, `GET /ai-chat/sessions`, `GET /ai-chat/sessions/{sessionId}`, `DELETE /ai-chat/sessions/{sessionId}`, `POST /ai-chat/sessions/{sessionId}/messages` | Token | |
| Trends | `GET /trends` | Token | |

Hardware gateway ingestion (`/hardware/readings`) has a contract but no controller, so it is not exposed.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| CC-1 | High | Privacy (logs) | `common/exception/GlobalExceptionHandler.java` (no handler for `HttpMessageNotReadableException`); `backend/src/main/resources/application.yml:124-131` | A JSON body with a wrong-type value is logged at WARN, including the rejected value. Spring's `DefaultHandlerExceptionResolver` logs `Resolved [<exception>]` for the framework exceptions it handles (this repo's test output shows such a line for another exception type), and Jackson's message contains the value. Checked with jackson-databind 2.21.4: `"weightKg":"85kg"` → `Cannot deserialize value of type java.lang.Double from String "85kg"`. This affects every JSON endpoint: registration and profile (age, height, weight), sensor readings (values), alert status and AI Chat. It breaks the rule that logs never contain health values. The response itself is fine (`400 "Bad request."` with the standard body). | Add a `GlobalExceptionHandler` method for `HttpMessageNotReadableException` that keeps today's `400` body and logs the class name only. Also set `org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver` to `ERROR` in `application.yml`. Add a log-capture test that sends a health value. | S | **Fixed.** `GlobalExceptionHandler.handleUnreadableBody` handles `HttpMessageNotReadableException`: the same `400` "Bad request." body as before, logged as the class name and the request path (no query string, no message). The other framework exceptions whose messages can quote a request value (type mismatches of query or path parameters, missing parameters, …) are resolved by Spring's `DefaultHandlerExceptionResolver`; its logger is set to `ERROR` in `application.yml`, so their WARN line is gone while their `400` body is unchanged. A global type-mismatch handler was not added because it would take precedence over the Trends advice (`TrendExceptionHandler`, outside this session's scope) and change its `400` body. Tests: `RequestValueLoggingTests.wrongTypeWeightInProfileUpdateIsNotLogged` (`"weightKg":"85kg"`; asserts no log line contains `85kg`), `malformedRegistrationJsonIsNotLogged`, `wrongTypeQueryParameterIsNotLogged`. *Note (session 2, SD-4):* on `GET /api/v1/sensor-readings` a query type mismatch (`from`, `to`, `limit`) is not left to Spring's default: `SensorReadingExceptionHandler` returns `422` with the parameter name in `errors[0].field`, never echoing the value. | |
| CC-2 | High | Dependencies (CVEs) | `backend/pom.xml:10` (Spring Boot 3.5.16 manages Tomcat 10.1.55 and Jackson 2.21.4) | An OSV check on 2026-11-25 of the 161 runtime dependencies found 38 advisories in 13 packages. Two packages sit on the inbound request path. **tomcat-embed-core 10.1.55:** 5 Critical, 1 High, 1 Moderate, fixed in 10.1.56–10.1.59. Several concern DIGEST/FORM authentication, the rewrite valve and HTTP/2 SNI, which RepoCare does not use, but CVE-2026-55276, CVE-2026-65182 and CVE-2026-55956 are general. **jackson-core/-databind 2.21.4:** 5 High (parser denial of service), fixed in 2.21.7. Any signed-in user's JSON body is parsed, and sign-up is open. Spring Boot 3.5.16 is the last 3.5.x on Maven Central, so a Boot patch bump will not fix these. | Override in `pom.xml` properties: `tomcat.version` 10.1.62 and `jackson-bom.version` 2.21.9 (latest on Maven Central today). Run the full suite and redeploy. Plan Spring Boot 4.0 after the freeze (L). (D5) | S | **Fixed.** `backend/pom.xml`: `tomcat.version` 10.1.62 and `jackson-bom.version` 2.21.9, the newest patches in each line on Maven Central. OSV on 2026-11-26: tomcat-embed-core 10.1.55 had 7 advisories and 10.1.62 has none; jackson-databind 2.21.4 had 9 and jackson-core 2.21.4 had 2, and 2.21.9 has none for either. Full suite green (Verification). Redeploy needed. Spring Boot 4.0 after the freeze. | |
| CC-3 | Low | Dependencies (not reachable or outbound only) | `backend/pom.xml`, `carelink-bridge/package.json:20` | Other advisories: spring-webmvc 6.2.19 (2 Critical, in SSE fragment rendering and `XsltView`, neither used; fixed only in 7.0.9); Netty 4.1.135 (SPDY, WebSocket, CORS, Bzip2, SNI; used only by outbound Google clients); httpclient5 5.5.2 and httpcore5 5.3.6 (outbound); guava 33.5.0 (Java deserialization, not used); opentelemetry-api 1.49.0; log4j-api 2.24.3 (`MapMessage` JSON, while Logback is the logger). In carelink-bridge, `npm audit` reports `qs` 6.16.0 (Moderate denial of service, fixed in 6.17.1). | Accept for the freeze. Bump `qs` to 6.17.1. Pick up Netty and httpcore fixes with the Boot 4 upgrade. | S | **Accepted** for the freeze. The backend advisories are on paths RepoCare does not use, or on outbound-only clients; they will be picked up with the Spring Boot 4 upgrade. The `qs` bump is in `carelink-bridge/` (Medtronic, the Sensors and Devices area), which another session owns during this freeze. Bump it there. | |
| CC-4 | Low | CI | `.github/workflows/backend-ci.yml:14-40` | Backend CI has no `permissions:` block (the token gets the repository default, possibly write access) and no `timeout-minutes`; the bridge workflow has both. No dependency or secret scanning runs, which is how CC-2 went unnoticed. The Flutter app (54 test files) has no CI job. | Add `permissions: contents: read` and `timeout-minutes: 30`. Add Dependabot (maven, npm, github-actions) or an OSV scan step. Add a `flutter analyze` + `flutter test` workflow. | S–M | **Fixed** (permissions and timeout): `.github/workflows/backend-ci.yml` has `permissions: contents: read` and `timeout-minutes: 30`. **Accepted** for the rest: a dependency or secret scan (Dependabot would open pull requests on the shared repository, which is a team decision) and a Flutter CI job are effort M, after the freeze. | |
| CC-5 | Low | Configuration docs | `ai/AnthropicAiConfiguration.java:50,67-71`, `ai/AnthropicVisionConfiguration.java:22-25`, `ai/embedding/GeminiEmbeddingConfiguration.java:23,39-44`; `docs/DEPLOYMENT.md:180-190`, `docs/LOCAL_DEVELOPMENT.md:83-87`, `backend/.env.example:77,83` | `ANTHROPIC_API_KEY` and `GEMINI_API_KEY` are both required for the backend to start (outside the `test` profile their beans throw when the value is blank). The docs say "Required when … enabled" and "Future Mayo RAG embedding support will require". A fresh local run or deploy without `GEMINI_API_KEY` fails at startup. | State in all three files that both keys are required at startup. | S | **Fixed** (docs). `docs/DEPLOYMENT.md`, `docs/LOCAL_DEVELOPMENT.md` and `backend/.env.example` state that both `ANTHROPIC_API_KEY` and `GEMINI_API_KEY` are required at startup. | |
| CC-6 | Low | Configuration docs | `docs/LOCAL_DEVELOPMENT.md:29`, `backend/.env.example`, `docs/DEPLOYMENT.md:127-197` | `.env.example` is described as listing every variable, but it has no `REPOCARE_MEDTRONIC_*` entries (`application.yml:79-119`). `DEPLOYMENT.md` omits `MEAL_AI_MODEL`, `MEAL_AI_REVIEW_ENABLED`, the multipart limits, and the Medtronic flags that must stay off on shared deployments (`manual-completion-enabled`, `emulator-capture.enabled`). | Add the missing variables with their defaults. In `DEPLOYMENT.md`, list the dev-only flags that must stay `false` on Render. | S | **Fixed** (docs). `backend/.env.example` lists every `REPOCARE_MEDTRONIC_*` variable with its default, and the meal limit variables. `docs/DEPLOYMENT.md` lists the meal variables and the multipart limits, and names `REPOCARE_MEDTRONIC_MANUAL_COMPLETION_ENABLED` and `REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ENABLED` as switches that must stay off on Render. | |
| CC-7 | Low | Docs (stale status) | `README.md:620,630,642,654`, `docs/PROGRESS.md:33`, `backend/README.md:3,60` | README and PROGRESS still call Meal Analysis "PROVISIONAL / NOT YET IMPLEMENTED" (the backend is implemented; the Flutter screen is not). README also says Health Alerts status mutation is "not yet implemented" and Report Insights "generation workflow remains incomplete". `backend/README.md` calls the backend a "foundation" with "thin authenticated read APIs". | Update the status lines to match `docs/API_STRUCTURE.md` and the code, e.g. Meal Analysis: "Backend implemented; Flutter UI not built". | S | **Fixed** (docs). `README.md` (Report Insights, Health Alerts, Meal Analysis), `docs/PROGRESS.md` (Meal Analysis) and `backend/README.md` (no longer "foundation" or "thin read APIs") now match `docs/API_STRUCTURE.md`. The README Health Summary line is in session 2's area and was not changed. | |

### Tests

| Area | Review | After fix session A |
|------|-------|-------|
| `security` (`SecurityIntegrationTests`: public health check, 401 without/malformed/invalid token, principal uid, 403 body) | 7 | 7 |
| `common.exception` (`ErrorDispatchEmbeddedServerTests` 6, `AiChatExceptionHandlerTests` 4, `GlobalExceptionHandlerLoggingTests` 3, `RequestValueLoggingTests` 3, `UploadLimitResponseTests` 2) | 13 | 18 |
| `common.logging` (`RequestLoggingFilterIntegrationTests` 9, `RequestLoggingEmbeddedServerTests` 1) | 10 | 10 |
| `config` (`FirebaseCredentialsLoaderTests` 4, `FirebaseAdminConfigMessagingTests` 1) | 5 | 5 |
| **Total** | **35** | **40** |

Top missing tests (item 2 at the review is covered by `RequestValueLoggingTests`):

1. **A route inventory test.** Read every mapping from `RequestMappingHandlerMapping` and assert `401` without a
   token, except an explicit allow list. Today only Meal, Auth, Profile and a few other features check `401` for their
   own paths, and `SecurityIntegrationTests` uses a test-only path.
2. A CI dependency scan that fails on new High or Critical advisories (CC-2, CC-4).

### Known limitations

- The dependency check covers the backend runtime classpath (OSV) and the carelink-bridge production packages
  (`npm audit`) as of 2026-11-25. Flutter packages were not audited (no advisory tool in the repo).
- No CORS configuration, so browser clients are unsupported (intended for the mobile-only prototype).
- Render's free instance sleeps; the first request after idle is slow. Not changed by this review.
