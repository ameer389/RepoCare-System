# Feature Review Before Code Freeze (November 2026)

Technical and quality review of backend features before the code freeze. Each session reviews a group of features
against `shared/` (the source of truth) and `docs/`. AI Chat was reviewed separately in
`docs/AI_CHAT_QUALITY_CHANGES_2026-11.md` and is not repeated here.

## How to read this file

| Session | Date | Features | Status |
|---------|------|----------|--------|
| 1 | 2026-11-25 | Medical Reports, Report Insights, Health Alerts | Done (review, decisions and fixes) |
| 2 | — | (next session) | Not started |
| 3 | — | (next session) | Not started |

Each feature section has the same parts: Summary, Findings, Tests, Known limitations.

**Finding IDs** use a feature prefix: `MR` Medical Reports, `RI` Report Insights, `HA` Health Alerts. Later sessions add
their own prefixes. IDs are never reused.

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
