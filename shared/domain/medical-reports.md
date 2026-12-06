# Medical Reports Domain Design

---

# Document Information

## Purpose

This document defines the domain design of the Medical Reports feature in RepoCare.

It is synchronized with the locked Medical Reports v1 checkpoint and describes business rules, report lifecycle, processing boundaries, storage strategy, and relationships with other system components before production implementation.

This document does not define controller code, Flutter UI logic, or implementation-level Java classes.

---

## Scope

This document covers:

- Supported upload expectation values
- Backend-detected panel types
- Medical report lifecycle
- Mixed report storage model
- Biomarker model
- Processing workflow
- Storage strategy
- Business rules
- Relationships with other system components
- Feature boundaries

---

## Dependencies

The Medical Reports feature depends on:

- Firebase Authentication
- Firebase Storage
- Cloud Firestore
- Server-side native PDF extraction
- Abstracted OCR provider integration
- Spring Boot backend processing pipeline
- Backend validation services
- Backend biomarker extraction services

The accepted v1 extraction path uses Apache PDFBox native extraction first for PDFs and Google Document AI OCR for images or PDF fallback, behind the backend OCR provider boundary.

The AI module may consume processed validated report data, but it is not part of the medical report processing pipeline.

Flutter is only a client that uploads reports through backend APIs and displays returned DTOs.

Flutter must not process reports, extract biomarkers, access Firestore directly, or access Firebase Storage directly.

---

## Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/api-contracts/medical-reports.md
shared/dto-specs/Medical-Reports/
```

---

# Overview

Medical Reports is one of the core features of RepoCare.

It enables users to upload supported laboratory reports in PDF or image format, extract medical text through native PDF extraction or OCR, convert extracted content into structured biomarkers, and store the results securely for visualization, trend tracking, health summaries, alerts, and AI retrieval.

Medical report processing is asynchronous. Users upload a report and receive an initial `PROCESSING` status while the backend continues extraction, normalization, contextual panel detection, report-specific parsing, validation, and storage independently.

The public upload request field remains `reportType`. Its meaning is the user-selected expected or primary report type, not the final detected truth. Internally this may be represented as `selectedReportType`.

Backend detection is the source of truth for processed report contents.

---

# Feature Boundaries

## Medical Reports Owns

The Medical Reports feature owns:

- Report upload lifecycle
- Original report storage
- Native PDF extraction routing
- OCR provider orchestration through an abstraction
- Text and layout normalization
- Contextual panel detection
- Report-specific candidate extraction
- Canonical biomarker mapping
- Candidate validation and conflict resolution
- Schema completion for detected panels only
- Unit normalization
- Reference range resolution and validation
- Biomarker flag calculation
- Report status management
- Structured report data storage
- Report retrieval
- Report deletion
- Retry processing

## Medical Reports Does Not Own

The Medical Reports feature does not own:

- Flutter UI rendering
- Firebase Authentication user registration
- AI chat response generation
- Report Insight generation as a requirement for `COMPLETED`
- Meal image analysis
- Sensor data ingestion
- Reminder generation
- Final health score calculation
- Emergency medical decision-making
- Medical diagnosis

---

# Report Type Semantics

Allowed upload `reportType` expectation values:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE
- MIXED

`MIXED` means the user expects the file may contain multiple laboratory test groups. It is not a sixth detected medical panel.

Processed reports support `detectedReportTypes[]`. Allowed detected panel values are only:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE

`MIXED` must never appear inside `detectedReportTypes[]`.

The deterministic order for multiple detected types is:

```text
CBC
LFT
KFT
LIPID_PROFILE
BLOOD_GLUCOSE
```

The first detected type does not mean it is the primary panel. User expectation remains represented separately by `reportType` or internal `selectedReportType`.

---

# Mixed Report Storage Model

One uploaded physical file remains one `MedicalReport` and one Firestore `medicalReports` document.

RepoCare must not create one `MedicalReport` per detected panel.

Biomarkers remain a single flat embedded array inside the `medicalReports` document:

```text
biomarkers[]
```

Each biomarker carries:

```text
panelType
```

RepoCare does not persist `isMixed` because it is derived from:

```text
detectedReportTypes.size > 1
```

RepoCare does not add nested `panels[]` in v1.

Schema completion applies only to backend-detected panels. The user-selected `reportType` must never create null-filled schema completion for a panel that was not actually detected.

---

# Standardized Report Schema

Each supported report panel has a fixed canonical biomarker schema maintained by the backend.

If a biomarker belongs to a backend-detected panel schema but is absent from the uploaded report, the structured result keeps the biomarker with:

```text
value = null
flag = null
```

This guarantees a consistent data model for:

- Flutter display
- Backend services
- Historical comparison
- Health summary generation
- AI retrieval
- Future report reprocessing

---

# CBC V1 Frozen Scope

CBC support for Medical Reports v1 is **FROZEN AFTER FINAL ACCEPTANCE**. Future CBC changes require a separate explicit scope, version, or reopening decision.

The freeze was reopened once, for input validation only: negative numeric values are rejected for every v1 analyte (see Numeric Value Validation and the Decision Log). No other CBC behaviour changed.

The canonical CBC schema contains exactly these 23 biomarkers:

```text
HGB
RBC
HCT
MCV
MCH
MCHC
WBC
PLT
NEUT_PCT
LYMPH_PCT
MONO_PCT
EOS_PCT
BASO_PCT
RDW_CV
RDW_SD
MPV
PDW_CV
PCT
NEUT_ABS
LYMPH_ABS
MONO_ABS
EOS_ABS
BASO_ABS
```

CBC v1 keeps these safety rules:

- NLR is not part of the canonical schema.
- Biomarkers are not derived. Segmented, Band, and Staff are excluded, and total Neutrophils must not be calculated from them.
- MCHC uses canonical unit `g/dL`; a reported `%` value must never be converted to `g/dL`.
- RDW_SD uses canonical unit `fL`; a reported `%` value must never be converted to `fL`.
- A generic or bare RDW label may resolve to RDW_CV only when an associated `%` unit establishes CV semantics. Generic RDW must never imply RDW_SD.
- Valid report-provided references take precedence over trusted fallback references. Missing evidence is preferred over a wrong association.
- Source reference ranges are preserved as reported and are not medically corrected.

## CBC Validation Record

The final development and baseline regression sets passed their functional expectations. An apparent WBC discrepancy in the external Holdout B oracle was confirmed to be correct canonical unit normalization by the backend, not a production defect.

The accepted implementation retains conservative geometry, alias, unit, and conflict rules. Missing data remains preferable to an unsafe association, and no report-specific exception was added.

---

# Biomarker Model

A biomarker represents one standardized laboratory indicator from a processed report.

Each public biomarker output supports:

| Field | Description |
|------|-------------|
| code | Standard biomarker code. |
| displayName | User-facing biomarker name. |
| panelType | Backend-detected owning panel type. |
| value | Extracted numeric value, or null when missing/unsafe. |
| valueComparator | EQ, LT, LTE, GT, GTE, or null when value is null. |
| unit | Standardized measurement unit. |
| referenceMin | Minimum reference value when available. |
| referenceMax | Maximum reference value when available. |
| referenceRule | RANGE, LT, LTE, GT, GTE, or NONE. |
| flag | LOW, NORMAL, HIGH, or null. |
| order | Display order inside the panel schema. |

Internal biomarker representation must also support:

```text
referenceSource: REPORT | TRUSTED_FALLBACK | NONE
referenceRangeRaw
interpretationCategory   // optional where locked for a panel
OCR/extraction confidence
extraction metadata
```

These internal fields are not public DTO fields in v1 unless a feature contract explicitly says otherwise.

## Blood Glucose Input Units

For supported blood, serum, or plasma glucose concentration biomarkers, the input spellings `mg%` and `mg %` are accepted as equivalent to `mg/dL`.

This applies only to:

- GLUCOSE_FASTING
- GLUCOSE_RANDOM
- GLUCOSE_UNSPECIFIED
- GLUCOSE_POSTPRANDIAL_2H

The numeric value is unchanged and persisted public output remains canonical `mg/dL`.

HbA1c `%` remains a true percentage and must not be interpreted as `mg/dL`. Urine glucose remains unsupported.

---

# Reference Range Model

`valueComparator` and `referenceRule` are different concepts.

`valueComparator` describes the patient result:

```text
60
>60
>=90
<5
<=60
```

`referenceRule` describes the reference interval or rule:

```text
RANGE
LT
LTE
GT
GTE
NONE
```

Do not merge them.

The locked internal reference representation supports:

```text
referenceMin
referenceMax

referenceRule:
RANGE
LT
LTE
GT
GTE
NONE

referenceSource:
REPORT
TRUSTED_FALLBACK
NONE

referenceRangeRaw
```

Reference priority is always:

```text
valid report-provided reference
-> trusted fallback
-> no reference
```

Mayo Clinic Laboratories remains the trusted fallback family for v1 where an applicable locked entry exists.

## Built-in categorical bands

For some analytes RepoCare has no locked numeric fallback range but uses locked categorical bands instead (`TrustedReferenceCatalog`): `TOTAL_CHOLESTEROL`, `TRIGLYCERIDES`, `HDL_C`, `LDL_C`, `NON_HDL_C`, `GLUCOSE_FASTING`, `GLUCOSE_RANDOM`, and `HBA1C`. They apply only when the report has no valid reference for the result.

A result classified by a band is stored with:

```text
flag = LOW | NORMAL | HIGH (from the band; null when the value falls in a gap between bands or overlaps two bands)
referenceRule = NONE
referenceSource = NONE
referenceMin = null
referenceMax = null
```

So a stored biomarker with a non-null `flag` and `referenceSource = NONE` means "classified by RepoCare's standard bands, not by a range printed on the report". Consumers must not describe such a result as compared with the report's range (see `shared/domain/report-insights.md`, Flag-to-Text Mapping).

Fallback ranges must live in a dedicated versioned catalog or resolver, not inside report parsers.

RepoCare must not silently medically correct suspicious OCR values or ranges.

---

# Biomarker Flag Values

Public flag values remain:

- LOW
- NORMAL
- HIGH

`referenceRule` is public because `referenceMin` and `referenceMax` alone cannot distinguish one-sided rules such as `<` versus `<=` or `>` versus `>=`.

`valueComparator` is public because Flutter must distinguish exact numeric results from bounded patient results. Do not add a redundant `displayValue` field.

Flags are informational only. They do not represent diagnosis, emergency severity, or treatment guidance.

Flag calculation must be comparator-aware. A bounded result threshold must not be treated as an exact value. If `LOW`, `NORMAL`, or `HIGH` cannot be determined with mathematical certainty from the bounded result and final validated reference rule, `flag` must be `null`.

Examples:

| Result | Reference | Flag |
|--------|-----------|------|
| `>60` | `>=60` | NORMAL |
| `>=90` | `>=60` | NORMAL |
| `<60` | `>=60` | LOW |
| `<=60` | `>=60` | null |
| `>60` | `60-120` | null |

---

# Report Lifecycle

The lifecycle hides internal processing details from Flutter and exposes only stable user-facing states through the API.

## Report States

| State | Description |
|--------|-------------|
| UPLOADING | Internal upload lifecycle state before processing begins. |
| PROCESSING | The report has been uploaded successfully and is being processed asynchronously by the backend. |
| COMPLETED | The pipeline produced safe supported structured medical data and persisted it successfully. |
| FAILED | A technical, processing, persistence, or readability failure prevented reliable processing or classification. |
| UNSUPPORTED | The document was readable and processable, but no supported v1 panel could be identified with sufficient evidence. |
| DELETED | The report has been permanently removed by the user. |

## API-Visible States

Flutter should only receive these states from the API:

| State | Description |
|--------|-------------|
| PROCESSING | Report is still being processed. |
| COMPLETED | Report is processed and ready. |
| FAILED | Processing failed and retry may be available. |
| UNSUPPORTED | No supported v1 panel could be safely identified from readable content. |

Do not add public lifecycle values such as `QUEUED`, `RETRYING`, or `MISMATCH`.

## Lifecycle Flow

```text
UPLOADING
    |
    v
PROCESSING
    |
    +--> COMPLETED
    |
    +--> FAILED
    |
    +--> UNSUPPORTED

FAILED
    |
    +--> PROCESSING  (retry)
    |
    +--> DELETED

COMPLETED
    |
    +--> DELETED

UNSUPPORTED
    |
    +--> DELETED
```

Retry is allowed only for `FAILED` in v1.

---

# Completed, Unsupported, and Failed

## COMPLETED

`COMPLETED` means the processing pipeline produced safe supported structured medical data and persisted it successfully.

A partial supported panel may still be `COMPLETED`.

Individual biomarkers that cannot be extracted safely may remain `null` without failing the entire report.

## UNSUPPORTED

`UNSUPPORTED` means the document was readable and processable, but no supported v1 panel could be identified with sufficient evidence.

Examples:

- Urinalysis only
- Thyroid report only
- Vitamin report only
- Readable laboratory content with insufficient evidence for any supported v1 panel

## FAILED

`FAILED` means a technical, processing, persistence, or readability failure prevented reliable processing or classification.

Examples:

- OCR provider timeout or outage
- Storage read failure
- PDF decode failure after report creation
- Unexpected processing exception
- Persistence failure
- Image or document too unreadable to obtain usable text
- PDF with more than 20 pages (processing page limit)
- Native PDF extraction longer than 60 seconds, or an OCR request longer than 120 seconds (processing time limits)

Poor readability must not be classified as `UNSUPPORTED` when the system cannot determine what the document actually contains.

---

# Type Mismatch Behavior

Old behavior where a report becomes `UNSUPPORTED` merely because it does not match the user-selected `reportType` is obsolete.

New behavior:

| Scenario | Result |
|----------|--------|
| Selected type present in detected types | `COMPLETED` |
| Selected type absent but another supported panel detected | `COMPLETED`; mismatch may be derived for UI or business messaging |
| Selected `MIXED` and one supported panel detected | `COMPLETED` |
| Selected `MIXED` and multiple supported panels detected | `COMPLETED` |

Mismatch is not a lifecycle status.

---

# Document Extraction

RepoCare v1 routes extraction as follows:

```text
Image
-> OCR

PDF
-> try server-side native PDF extraction first
-> native text quality gate
-> if usable, use native extraction
-> if unusable, OCR the whole PDF
```

Native PDF extraction uses Apache PDFBox. Google Document AI performs OCR for images and PDFs whose native text is unusable.

Failure to detect a supported panel must not itself trigger OCR fallback. OCR fallback is based on extraction quality, not medical classification results.

Raw persistence naming should use:

```text
rawExtractedText
extractionSource: NATIVE_PDF | OCR
```

When OCR is used, provider and version metadata may be retained internally.

`rawExtractedText`, extraction provenance, provider metadata, and storage paths are not exposed through public Flutter APIs.

---

# Common Extracted Document Boundary

Native PDF extraction and OCR converge into a common internal extracted-document representation before medical processing.

Conceptually it may carry:

- Pages
- Text
- Lines or tokens
- Page numbers
- Layout or position data
- Extraction source
- Provider quality or confidence metadata where available

The medical pipeline must not depend directly on PDFBox, Vision, Document AI, or another provider SDK.

This internal model is not exposed to Flutter.

---

# Panel Detection

Panel detection is contextual.

General rule:

```text
explicit or clear evidence -> low threshold / fast path
ambiguous evidence -> stronger local evidence required
contradictory specimen or context -> block only that local evidence
selected reportType -> expectation only, never detection evidence
```

Detection must use:

- Specimen and context when relevant
- Local section, table, or row context
- Canonical aliases
- Surrounding evidence

RepoCare must not describe or implement detection as simple global alias matching.

Urinalysis remains a negative context for false positives such as:

- Urine Glucose
- Urine Albumin
- Urine Creatinine
- Urine WBC/RBC

---

# Processing Pipeline

Medical report processing is performed asynchronously after the report has been uploaded successfully.

The processing workflow is executed entirely by the Spring Boot backend.

Flutter does not participate in extraction, parsing, validation, normalization, panel detection, or biomarker extraction.

Final conceptual pipeline:

```text
Upload Request
-> Request Validation
-> Store Original File
-> PROCESSING / background dispatch
-> Document Extraction
-> Common Extracted Document
-> Text/Layout Normalization
-> Panel Detection
-> Report-Specific Parsing
-> Raw Biomarker Candidates
-> Canonical Biomarker Mapping
-> Candidate Validation / Conflict Resolution
-> Schema Completion
-> Unit Normalization
-> Reference Range Resolution
-> Reference Validation
-> Comparator-Aware Flag Calculation
-> Optional Internal Interpretation Category
-> Final Structured Report Validation
-> Persist MedicalReport
-> COMPLETED
-> downstream Health Alerts; Health Summary, Report Insights, and AI context read on demand
```

Report Insights and AI context read the completed report on demand (Report Insights is computed on read, with no generation step). A failure in Report Insights or AI must never change the `MedicalReport` from `COMPLETED` to `FAILED`.

AI/RAG must consume processed validated structured data, not raw extracted text by default.

AI/RAG may consume structured bounded result meaning such as `eGFR >60`, but must not treat the numeric threshold as a falsely exact value.

For supported monotonic positive unit conversions, unit normalization converts the numeric threshold and preserves `valueComparator` unchanged.

---

# Parser Responsibility

RepoCare v1 keeps five report-specific parsers:

- `CbcReportParser`
- `LftReportParser`
- `KftReportParser`
- `LipidProfileParser`
- `BloodGlucoseParser`

There is no `MixedReportParser`.

Parsers extract panel-specific candidates from the common extracted document and detected local panel context.

Parser/extraction behavior must preserve bounded result operators. A result such as `>60` becomes numeric `value = 60` with `valueComparator = GT`. If OCR or extraction loses the comparator and it cannot be recovered deterministically, do not silently assume `EQ`; use safe unresolved behavior with `value = null`, `valueComparator = null`, and `flag = null`.

## Numeric Value Validation

No v1 analyte can have a negative result. A candidate whose numeric value is below zero (for example `-13.5` read from `Hemoglobin : -13.5 g/dL`, where a dash or OCR noise sits next to the number) is rejected as input. It never becomes a stored value:

- the biomarker keeps `value = null`, `valueComparator = null`, and `flag = null`;
- it does not count toward an `ABNORMAL_BIOMARKER` Health Alert;
- it does not appear in Report Insights.

Zero remains a valid value (for example `BASO_PCT = 0`). This applies to all five panels.

Parsers must not own:

- Trusted fallback ranges
- Final flags
- Firestore persistence
- Firebase Storage
- AI calls
- Report Insight logic
- Health Summary
- Health Alerts

---

# Conflict Resolution

Safety behavior:

- Identical duplicated OCR candidates may collapse.
- Stronger local result-row evidence may beat a weaker textual mention.
- Conflicting candidates that cannot be resolved deterministically must not be guessed.
- Unresolved values may remain `null`.
- Unsafe structured numeric data must not be persisted as confident data.

---

# Asynchronous Processing

Medical Report processing remains asynchronous.

The v1 mechanism is:

- Dedicated bounded Spring `TaskExecutor`
- Firestore report lifecycle as the source of truth
- Internal processing attempt identity or guard
- `processingStartedAt` or equivalent internal processing metadata
- Stale `PROCESSING` recovery to `FAILED`, at startup and every 10 minutes (configurable), with the existing failure Health Alert
- Stale `UPLOADING` cleanup at the same times: an upload interrupted before processing started is deleted together with any stored original file
- Configurable stale threshold (default 30 minutes, measured from `processingStartedAt` for `PROCESSING` and from `createdAt` for `UPLOADING`)
- Recovery is safe when several backend instances run it at once: every transition is a guarded Firestore transaction, and only the instance whose transition applied raises the alert or deletes the file
- Processing limits: at most 20 PDF pages; native PDF extraction stops after 60 seconds (checked between pages); an OCR request times out after 120 seconds. Exceeding a limit makes the attempt `FAILED` with the usual failure Health Alert
- External calls (Firebase Storage, Firestore, Document AI) use the Google client libraries' bounded retries; the backend adds no retry loop of its own
- Full report retry only from `FAILED`
- Full executor queue (the job is rejected): a rejected upload is rolled back completely (stored original file and report document deleted, no Health Alert) and returns `503` with `Retry-After`; a rejected retry puts the report back to `FAILED` for the new attempt (still retryable), restores its failure Health Alert, and returns `503` with `Retry-After`. "Busy" is a response, never a lifecycle status. `Retry-After` is configurable (default 30 seconds)
- No automatic full-pipeline restart loop
- Delete-during-processing protection
- Flutter polls `GET /api/v1/reports/{reportId}`
- No WebSocket, SSE, or direct Firestore listener required
- No RabbitMQ, Kafka, Redis, or Cloud Tasks required for v1
- Replaceable `ReportProcessingDispatcher` boundary for future infrastructure changes

---

# Architectural Interfaces

Do not create or document an interface for every class.

Replaceable or external boundaries may include:

- `ReportProcessingDispatcher`
- `ReportFileStorage`
- `OcrProvider`
- `NativePdfTextExtractor`
- `PanelParser`
- `MedicalReportReadRepository` / `MedicalReportWriteRepository`

Fallback ranges and categorical bands live in `TrustedReferenceCatalog`, resolved through `ReferenceRangeResolver`.

Internal deterministic stages may remain regular Spring services.

`MedicalReportProcessingJob` coordinates the pipeline for one processing attempt only. It must not become a God service.

---

# Storage Strategy

Medical Reports stores both the original uploaded document and the processed structured data.

## Firebase Storage

The original uploaded report is stored in Firebase Storage.

Storage path:

```text
users/{uid}/reports/{reportId}/original
```

Rules:

- Flutter does not upload directly to Firebase Storage.
- Spring Boot backend uploads the file.
- Backend validates ownership before returning file access.
- Public API responses must not expose raw storage paths.

## Firestore

Report metadata, internal raw extraction data, and extracted biomarkers are stored in the `medicalReports` collection.

Each document represents one physical uploaded report.

All biomarkers are embedded inside the report document as one flat array.

Firestore subcollections are intentionally not used for biomarkers.

Internal model direction includes:

```text
uid
reportName
selectedReportType
detectedReportTypes[]
status
reportDate
uploadedAt
processedAt
fileName
storagePath
rawExtractedText
extractionSource
ocrProvider
ocrProviderVersion
processingAttempt
processingStartedAt
extractionVersion
biomarkers[]
createdAt
updatedAt
```

Each biomarker supports:

```text
code
displayName
panelType
value
valueComparator
unit
referenceMin
referenceMax
referenceRule
referenceSource
referenceRangeRaw
flag
order
```

Firestore structure is not the public API contract.

---

# Retry Processing

Retry processing allows the backend to process a failed report again without requiring a new upload.

Retry is allowed only for reports in the `FAILED` state.

Retry is not allowed for:

- PROCESSING
- COMPLETED
- UNSUPPORTED

Retry reuses the original uploaded file stored in Firebase Storage.

Retry does not create a new report document.

The existing report document is updated after processing finishes.

---

# Deletion

Users may delete reports regardless of current status.

Deletion applies to:

- PROCESSING
- COMPLETED
- FAILED
- UNSUPPORTED

Deleting a report permanently removes:

- Original uploaded file
- Report metadata
- Extracted biomarkers
- Internal raw extraction data
- Any legacy `reportInsights` documents for the report (Report Insights V1 stores none)
- Health Alerts linked to the report (`sourceType = MEDICAL_REPORT`, `sourceId = reportId`)

Deleted reports cannot be restored.

Deleted reports are not returned by the API.

A processing worker must not recreate or overwrite a deleted report.

A processing attempt that finishes while the report is being deleted must not leave a Health Alert for the deleted report: delete removes the linked alerts again after the report document is gone, and alert reconciliation removes the alerts it just created when the report no longer exists.

---

# Relationships With Other Components

Medical Reports serves as one of the primary health data sources within RepoCare.

| Component | Relationship |
|------------|-------------|
| Firebase Authentication | Provides authenticated user identity. |
| Firebase Storage | Stores original uploaded report files. |
| Cloud Firestore | Stores report metadata, internal raw extraction data, and structured biomarkers. |
| Native PDF Extractor | Extracts usable embedded text from PDFs before OCR fallback. |
| OCR Provider | Extracts text/layout from images and PDFs whose native text is unusable. |
| Health Summary | Reads completed structured biomarkers when the dashboard summary is computed on read; Medical Reports does not call Health Summary. |
| Report Insights | Reads completed biomarkers on each insight read (compute on read) and explains them from its knowledge base; Medical Reports does not call Report Insights. |
| AI Module | Retrieves processed report context through RAG retrieval. |
| Flutter App | Uploads reports and displays DTOs returned by backend APIs. |
| Trends Module | Uses historical biomarkers to show changes over time. |

Medical Reports does not directly invoke AI chat responses.

The AI module retrieves processed data when needed through retrieval boundaries.

---

# Relationship With RAG

Processed medical report data may become part of the RAG context used by the AI module.

Allowed RAG context:

- User-selected report type
- Detected report types
- Report date
- Validated structured biomarkers
- Biomarker flags
- Report-level summaries
- Relevant health profile context
- Related sensor summaries

Not allowed as direct AI input by default:

- Raw Firestore documents
- Raw Firebase Storage paths
- Raw extracted text
- Internal processing metadata
- Credentials or user secrets

AI responses based on report data must remain non-diagnostic.

---

# Decision Log

| Date | Decision | Reason |
|------|----------|--------|
| 2026-11-25 | CBC freeze reopened for input validation only: negative numeric values are rejected for all v1 analytes (CBC, LFT, KFT, Lipid Profile, Blood Glucose). The biomarker stays `null` with no flag, so it raises no Health Alert and no Report Insight. | Review finding MR-1 (`docs/FEATURE_REVIEW_2026-11.md`): `Hemoglobin : -13.5 g/dL 13.0-17.0` was stored as `-13.5`, flag `LOW`. No v1 analyte can be negative, and unsafe numeric data must not be persisted as confident data. |
| 2026-11-25 | Results classified by built-in categorical bands keep `referenceSource = NONE` and `referenceRule = NONE` with a non-null flag; this combination is now documented (Built-in categorical bands). | Review finding MR-2: the storage shape was undocumented and Report Insights described these results as compared with the report's printed range. |
| 2026-11-25 | Processing limits: 20 PDF pages, 60 seconds of native PDF extraction, 120 seconds per OCR request; over a limit the attempt is `FAILED`. Stale `PROCESSING` recovery and stale `UPLOADING` cleanup run at startup and every 10 minutes. | Review findings MR-3, MR-4, MR-10: a long or hostile PDF could hold a worker, and a hung attempt stayed `PROCESSING` until the next restart. |
| 2026-12-07 | Executor rejection (queue full) now returns `503 Service Unavailable` with `Retry-After` (configurable, default 30 seconds) on upload and retry. A rejected upload is fully rolled back (stored original file and report document deleted, no Health Alert). A rejected retry leaves the report `FAILED` for the new attempt (still retryable) with its failure Health Alert restored. This REVERSES the earlier decision that a rejected upload keeps a durable `FAILED` report for retry. No new lifecycle status. | Under load (13th+ concurrent job) the client received `500 Unexpected server error.` while a `FAILED` report and a failure Health Alert were left behind, so a re-upload created a duplicate report. |

---

# Future Extensions

The Medical Reports domain is designed to support future enhancements without changing the core architecture.

Potential future extensions include:

- Additional laboratory report types
- Improved OCR processing
- Automatic report type detection UI improvements
- Reprocessing using newer extraction versions
- Laboratory-specific extraction templates
- Multi-language laboratory reports
- Advanced historical comparison
- Physician-ready report exports
- Better confidence scoring
- OpenAPI-generated contracts
