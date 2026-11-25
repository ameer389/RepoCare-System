# RepoCare Architecture

RepoCare uses layered architecture to keep the system scalable, maintainable, and clear for all teams.

The main architectural rule is:

```text
Flutter displays and sends requests.
Spring Boot owns business logic and data access.
Firebase is infrastructure.
AI and Hardware work through backend-controlled boundaries.
```

---

# Layers

RepoCare is divided into four main layers:

```text
Presentation Layer
Application Layer
Data Layer
Hardware Layer
```

---

## Presentation Layer

The Presentation Layer is the Flutter mobile application.

It owns:

- Screens
- Widgets
- Navigation
- UI state
- User interaction
- Visualization
- Calling backend APIs
- Firebase Authentication client flow

Flutter is an API consumer.

Flutter must not contain:

- Backend business logic
- Direct Firestore access
- Direct Firebase Storage access
- OCR processing
- Medical report parsing
- Biomarker extraction
- Biomarker classification
- Health score calculation
- Health alert generation
- Report insight generation
- Sensor reading normalization as the source of truth
- AI prompt orchestration
- RAG context selection
- Direct AI provider calls

---

## Application Layer

The Application Layer is handled by the Spring Boot backend.

It owns workflows such as:

- Authentication verification
- Authorization
- Profile management
- Medical report processing
- OCR orchestration
- Biomarker extraction
- Report insight generation
- Health summary generation
- Health alert generation
- Meal analysis workflows
- Device management
- Sensor reading validation and normalization
- Hardware ingestion
- AI orchestration
- RAG context preparation
- Trends aggregation

Backend controllers expose REST APIs.

Backend services own workflows and business rules.

Backend repositories own persistence boundaries.

---

## Data Layer

The Data Layer is owned by backend services and repositories.

It includes:

- Firebase Admin SDK
- Cloud Firestore
- Firebase Storage
- External API clients
- Repository classes
- Persistence boundaries

Flutter must never access Firestore directly.

Flutter must never access Firebase Storage directly.

Hardware must never write directly to Firestore.

AI modules must never read raw Firestore documents directly.

---

## Hardware Layer

The Hardware Layer covers:

- BLE sensors
- Wearable device concepts
- RepoCare Band hardware and haptic capability
- Optional Raspberry Pi / Gateway integration
- External API source support
- Sensor payload structure
- Offline buffering concepts
- Hardware reading metadata

The primary path is RepoCare Band -> BLE -> Flutter -> authenticated backend API. Optional gateway hardware uses a separate backend ingestion boundary.

Hardware must not write directly to Firestore.

Hardware must not receive Firebase service account credentials.

---

# Data Flow

The normal user-facing data flow is:

```text
Flutter screen
    ↓
Flutter state / controller
    ↓
Flutter repository
    ↓
Flutter remote datasource
    ↓
Spring Boot REST API
    ↓
Backend controller
    ↓
Backend service
    ↓
Backend repository / adapter
    ↓
Firebase Admin SDK / External provider
    ↓
Backend DTO response
    ↓
Flutter display
```

Steps:

1. Flutter collects user input or displays existing state.
2. Flutter state/repository layer calls backend REST APIs.
3. Flutter sends the Firebase ID Token with every protected user-facing request.
4. Backend security verifies the Firebase ID Token using Firebase Admin SDK.
5. Backend controllers validate HTTP boundaries and delegate to services.
6. Backend services coordinate OCR, AI, Firebase, repositories, health summaries, alerts, trends, and hardware processing.
7. Backend returns DTOs to Flutter for display.

---

# Communication Rules

- Flutter screens and widgets may communicate only with Flutter state, controller, repository, or datasource layers.
- Flutter repositories may communicate only with backend REST APIs and Firebase Authentication.
- Flutter must not communicate directly with Firestore.
- Flutter must not communicate directly with Firebase Storage.
- Flutter must not call AI providers directly.
- Flutter must not build AI prompts.
- Controllers may communicate with services.
- Services may communicate with repositories, Firebase Admin services, AI adapters, OCR adapters, and hardware adapters.
- Repositories handle persistence boundaries only.
- AI modules receive processed context through backend retrieval boundaries.
- Hardware communicates with backend ingestion APIs only.

---

# Authentication Flow

RepoCare uses Firebase Authentication for user authentication.

Flutter performs:

- Register
- Login
- Password reset
- Firebase ID Token retrieval

Backend performs:

- Firebase ID Token verification
- Authorization
- Ownership validation
- Business validation

Authentication flow:

```text
Flutter
    ↓
Firebase Authentication
    ↓
Firebase ID Token
    ↓
Spring Boot Backend
    ↓
Firebase Admin SDK verification
    ↓
Protected backend service
```

Rules:

- Flutter may use Firebase Authentication directly.
- Flutter sends Firebase ID Token to backend APIs.
- Backend verifies Firebase ID Token.
- Backend owns authorization.
- Flutter must not access Firestore directly.
- Flutter must not access Firebase Storage directly.

---

# Medical Report Processing Flow

Medical report processing is owned by the backend.

Flow:

```text
Flutter uploads report through backend API
    ↓
Backend validates file and user
    ↓
Backend stores original report in Firebase Storage
    ↓
Backend sets report to PROCESSING and dispatches background job
    ↓
Backend extracts document text/layout through native PDF extraction or OCR
    ↓
Backend converts extraction output into a common extracted-document model
    ↓
Backend performs text/layout normalization and contextual panel detection
    ↓
Backend runs report-specific parsers for detected panels
    ↓
Backend maps, validates, resolves conflicts, completes detected schemas, normalizes units, resolves references, and calculates flags
    ↓
Backend stores structured report data in Firestore
    ↓
Backend marks MedicalReport COMPLETED
    ↓
Downstream Health Alerts may run; Health Summary and Report Insights read the completed report on their next read (computed on read)
    ↓
Backend makes processed context available for AI Chat
```

Rules:

- Flutter does not run OCR.
- Flutter does not parse reports.
- Flutter does not extract biomarkers.
- Flutter does not classify biomarkers.
- Flutter does not upload directly to Firebase Storage.
- Raw extracted text is not exposed directly to Flutter.
- Firebase Storage paths are not exposed through public APIs.
- Report Insight or AI generation failure must not change a safely persisted `COMPLETED` MedicalReport to `FAILED`.

---

# AI Module Boundaries

The AI layer works through backend-controlled services.

The AI layer may support:

- AI Chat (a `REPORT_INSIGHT` question is answered from the same owned report's biomarkers; insight texts never reach the AI provider, and the AI layer does not generate report insights)
- Meal analysis explanation
- RAG-based health context retrieval

Trends v1 does not depend on AI; its nested `TrendSummary` is deterministic backend output.

`RetrievalManager` is the abstraction between AI and system data.

AI modules consume processed context, not raw reports, raw sensor packets, raw Firestore documents, or Firebase Storage paths.

Phase 9 implemented flow:

```text
Flutter -> Spring Boot -> backend authentication / ownership / safety
    -> deterministic personal retrieval + Mayo semantic retrieval
    -> Mayo evidence selector -> grounded context -> shared AiProvider
    -> response validation -> Flutter
```

Selective semantic intent assistance remains OFF by default; backend reconciliation and authorization
remain authoritative. Medical Reports truth is independent from Mayo explanatory evidence: identity,
value, unit, comparator, report reference range and LOW/NORMAL/HIGH flags are not rewritten by AI.
The production Mayo collection is selected by `REPOCARE_MAYO_COLLECTION`: production uses
`mayoKnowledgeChunks_r2` (parser v2) by default since 2026-10-10; `mayoKnowledgeChunks` remains as rollback
(`REPOCARE_MAYO_COLLECTION=PRODUCTION`). See
[AI Chat implementation](AI_CHAT_RAG_IMPLEMENTATION.md#phase-9-implemented-state-and-closure) for
retrieval bounds, source limitations and Amir/Osama shared-contract coordination.

AI Chat uses Hybrid RAG:

- Personal RepoCare data uses deterministic backend retrieval through approved services and repositories.
- Mayo Clinic Laboratories knowledge uses semantic vector retrieval through a backend-owned knowledge repository.

Personal structured health data must not be embedded into the Mayo knowledge index. Mayo RAG supports explanation and contextual knowledge only; it does not replace deterministic Medical Reports parsing, reference resolution, comparator-aware value handling, or `LOW`/`NORMAL`/`HIGH` flag calculation.

Generation and embeddings are separate responsibilities:

```text
AI Chat
    ->
AiProvider
    ->
configured generation provider

RAG
    ->
EmbeddingProvider
    ->
Gemini embedding implementation
```

AI Chat must reuse the shared `AiProvider` abstraction. Provider-specific generation behavior remains behind that layer.

Expected AI Chat flow:

```text
Flutter sends user message
    ↓
Backend validates user and session
    ↓
RetrievalManager selects safe processed context
    ↓
Backend builds AI prompt
    ↓
Backend calls AI provider through adapter
    ↓
Backend validates or filters response
    ↓
Backend stores assistant message and context references
    ↓
Flutter displays assistant response
```

AI modules must not receive:

- Raw Firestore documents
- Firebase Storage paths
- Gateway tokens
- Device secrets
- Firebase service account credentials
- External API secrets
- Raw hardware packets
- Raw extracted text by default

AI responses must remain informational and non-diagnostic.

---

# Document Extraction And Biomarker Pipeline

The Medical Reports pipeline is organized as modular stages:

```text
Upload Request
Request Validation
Store Original File
PROCESSING / background dispatch
Document Extraction
Common Extracted Document
Text/Layout Normalization
Panel Detection
Report-Specific Parsing
Raw Biomarker Candidates
Canonical Biomarker Mapping
Candidate Validation / Conflict Resolution
Schema Completion
Unit Normalization
Reference Range Resolution
Reference Validation
Flag Calculation
Optional Internal Interpretation Category
Final Structured Report Validation
Persist MedicalReport
COMPLETED
Downstream Health Alerts; Health Summary, Report Insights, and AI context read on demand
```

Document extraction must be source-agnostic after the common extracted-document boundary. Parsers must not depend directly on PDFBox, Google Vision, Document AI, or another provider SDK.

Panel detection uses contextual evidence:

- Explicit or clear evidence allows a low-threshold fast path.
- Ambiguous evidence requires stronger local evidence.
- Contradictory specimen/context blocks only that local evidence.
- The selected `reportType` is an expectation only and never creates detection evidence.

Urinalysis remains a negative context for false positives such as Urine Glucose, Urine Albumin, Urine Creatinine, and urine WBC/RBC.

Report-specific parsers should be added behind a replaceable parser boundary where useful.

Examples:

```text
CbcReportParser
LftReportParser
KftReportParser
LipidProfileParser
BloodGlucoseParser
```

Avoid one giant regex parser.

Canonical biomarkers should support:

- Codes
- Display names
- Aliases
- Units
- Unit mappings
- Reference ranges
- Reference rule
- Reference source internally
- Reference range raw text internally
- Panel type
- Optional internal interpretation categories
- Extraction confidence or metadata internally
- Flags

Replaceable or external Medical Reports boundaries may include:

- ReportProcessingDispatcher
- ReportFileStorage
- OcrProvider
- NativePdfTextExtractor
- PanelParser
- MedicalReportReadRepository / MedicalReportWriteRepository

Fallback ranges and categorical bands live in TrustedReferenceCatalog, resolved through ReferenceRangeResolver.

Internal deterministic stages may remain regular Spring services. MedicalReportProcessingJob coordinates the pipeline for one processing attempt only and must not become a God service.

---

# Hardware Integration

RepoCare is not a fully event-driven distributed system.

The core backend remains:

```text
Request / Response
Service-oriented
API-driven
```

Sensor data is asynchronous and may arrive periodically or in batches.

The primary current path is `RepoCare Band -> BLE -> Flutter -> authenticated backend Sensor Readings API -> backend validation/normalization -> processed storage`. The selected band uses XIAO nRF52840 Sense with MAX30102 heart-rate/SpO2 and AS6221 wrist-temperature sensors. DRV2605L plus a 3V vibration motor provides haptic capability; no backend haptic-command feature is defined in this cleanup.

The following gateway path is retained as an optional/future alternative:

```text
Sensor / Device
    ↓
Raspberry Pi / Gateway
    ↓
POST /api/v1/hardware/readings
    ↓
Backend hardware ingestion controller
    ↓
Backend validation and normalization
    ↓
Firestore sensorReadings
    ↓
Health Summary / Health Alerts / Trends / AI Context
    ↓
Flutter display through backend APIs
```

When optional gateway ingestion is used, it uses gateway authentication rather than Firebase user authentication.

Recommended header:

```text
X-Gateway-Token: <Gateway Token>
```

Hardware events or publisher-subscriber concepts may exist inside the hardware layer or gateway implementation, but they are not required as backend infrastructure in the current prototype.

Examples of hardware-side events:

```text
SensorReadingCollected
SensorDisconnected
LowBatteryDetected
SyncCompleted
```

Backend-facing communication remains documented through REST API contracts.

Rules:

- Hardware sends readings to backend ingestion APIs only.
- Hardware must not write directly to Firestore.
- Hardware must not receive Firebase service account credentials.
- Gateway tokens must not be stored in Flutter.
- Gateway tokens must not be committed to GitHub.
- Backend validates gateway identity before accepting readings.
- Backend maps gateway and device identifiers to the correct user.
- Sensor readings are informational only.
- Sensor readings are not clinical-grade monitoring.
- Sensor readings must not be used for emergency detection.
- Glucose readings must not be used for insulin decisions inside RepoCare.

---

# Health Summary Flow

Health Summary is generated by backend services.

V1 uses processed data from:

- Health profile
- Medical reports (`COMPLETED` only)
- Health alerts
- Devices (`connectedDevices` and `lastSensorSync` only; never the score or status)

Target sources that stay empty/null until their features own validated processed data:

- Sensor readings (sensor-derived summaries)
- Meal analyses

Flow:

```text
Flutter (or AI context) requests GET /api/v1/health-summary
    ↓
HealthSummaryGenerationService.rebuild(uid)
    ↓
Read current committed source truth (Profile, COMPLETED reports, active alerts)
    ↓
Calculate Heart Health Score + scoreBasis, Overall Status + attentionItems, latest report projection, deterministic summary
    ↓
Persist one complete snapshot + today's history item (on failure, return the last persisted snapshot)
    ↓
Return the snapshot
```

Source features do not call Health Summary; their committed data is picked up on the next read.

Rules:

- Flutter must not calculate health score.
- Flutter must not update Health Summary directly.
- Health Summary is informational and non-diagnostic.
- Health Summary should store lightweight dashboard-ready data only.
- The Heart Health Score (`healthScore`, `REPOCARE_HS_V1`) averages BMI, non-HDL cholesterol, and glucose component scores (3 of the 4 Life's Essential 8 health factors); it is `null` for users under 20, with missing age, or when any component is unavailable. `scoreBasis` shows each component. Only `COMPLETED` reports from the last 24 months count as evidence. Methodology: `shared/domain/health-summary.md`.
- Overall Status (`ATTENTION > INCOMPLETE > GOOD`) is independent from the Health Score and is never calculated from alert status or severity.
- `latestSummary` is deterministic backend wording; AI is not involved in score, status, or summary generation.
- Health Summary is computed on read: a failure never changes source-feature truth, never writes a partial document, and returns the last persisted snapshot.
- AI context uses the same computation path as the GET endpoint.
- The empty state has no synthetic alert and `lastUpdated = null`.
- The existing Health Summary model/document embeds approximately 90 daily `{date, score, scoreVersion}` points using Asia/Riyadh calendar days, written only on days when the summary is computed; same-day refresh replaces the existing point.
- No event bus, queue, or separate history collection is required for v1.

---

# Health Alerts Flow

Health Alerts are generated and persisted by backend services. The persisted alert is the source of truth; delivery is secondary.

Approved source types:

- `SYSTEM`
- `PROFILE`
- `MEDICAL_REPORT`
- `SENSOR_READING`
- `DEVICE`
- `MEAL_ANALYSIS`

Medical Reports is the implemented v1 generation integration. It runs only after a current-attempt final report mutation succeeds and performs source-scoped lifecycle reconciliation. Profile, Device, Sensor Reading, and Meal Analysis triggers remain future source-owner integrations. Report Insights and Health Summary do not produce Alerts.

Flow:

```text
Processed health event
    ↓
Backend evaluates alert rule
    ↓
Backend creates or updates health alert
    ↓
LOW: in-app only
MEDIUM/HIGH: implemented generic best-effort backend FCM push after new alert persistence
    ↓
Flutter reads full alert through authenticated backend API
    ->
Flutter may request READ or DISMISSED
```

Rules:

- Flutter does not create health alerts.
- Flutter does not write health alerts directly to Firestore.
- Alert severity is application-level priority, not clinical emergency severity.
- Health Alerts are informational and non-diagnostic.
- The approved Medical Report reason codes are `ABNORMAL_BIOMARKER`, `REPORT_PROCESSING_FAILED`, and `REPORT_UNSUPPORTED`.
- Profile, Device, Sensor, and Meal reason codes are catalog-ready, but their triggers/thresholds remain deferred to source-feature work.
- V1 deduplication uses `uid + reasonCode + sourceType + sourceId`; no complex anti-spam framework is required.
- Medical Report alerts use a deterministic hashed document ID for transaction-safe create-if-absent deduplication; the dedup identity is not exposed as a separate public field.
- FCM push display content is always generic and must not expose health details. Its data payload contains routing identifiers only.
- FCM delivery is best effort; failure never rolls back or deletes the alert and never changes Medical Report truth.
- Deduplicated alerts do not send again. Only definitive FCM `UNREGISTERED` triggers conditional cleanup of the matching stored token; ambiguous failures retain registrations.
- Flutter notification-client integration remains future work; backend delivery alone does not complete device notification UI.
- No event bus, notification queue, quiet-hours system, or scheduler is required.
- `healthAlerts` is the source of truth; `healthSummary.activeAlerts` is only a lightweight dashboard copy/cache.

## Notification Registration Flow

Backend PUT/DELETE registration, merge-safe `users/{uid}` persistence, and best-effort MEDIUM/HIGH FCM delivery are implemented. Flutter notification-client integration remains future work.

Flutter registers each app installation through authenticated backend APIs:

```text
Flutter obtains or refreshes FCM token
    ->
PUT /api/v1/notifications/registration
    ->
Backend derives UID from Firebase principal
    ->
Backend upserts installationId in users/{uid}.notificationRegistrations[]
```

Rules:

- Flutter never writes registrations directly to Firestore and never supplies a UID.
- The embedded list supports multiple installations and is bounded to five entries per user for the prototype.
- Reusing an `installationId` updates its token rather than creating a duplicate.
- Logout may remove the current installation through the DELETE registration endpoint.
- Backend removes a registration conditionally only for definitive FCM `UNREGISTERED`; ambiguous failures do not remove it.
- User-document writes must be merge-safe and preserve unrelated internal fields such as `notificationRegistrations`.
- Notification registrations do not have a separate Firestore collection.

---

# Trends Flow

Trends are generated by backend services.

Trends may use:

- Structured biomarkers from completed medical reports
- Processed daily sensor points
- Health Score daily history

Flow:

```text
Processed source data
    ↓
Backend aggregates time-based points
    ↓
Backend calculates simple trend direction
    ↓
Backend generates one deterministic nested TrendSummary per returned trend
    ↓
Flutter displays charts and trend cards
```

Rules:

- Flutter must not calculate trends as the source of truth.
- Flutter must not read Firestore directly.
- Trends are informational and non-diagnostic.
- Zero or one usable point omits a trend; two points return `UNKNOWN`; three or more may calculate multi-point direction.
- Biomarker Trends use exact `EQ` values only and preserve Medical Report flags.
- All v1 Trend points use `recordedDate: LocalDate` with Asia/Riyadh calendar days.
- Trends has no Firestore collection and no AI dependency in v1.
- Backend must not invent missing values.

---

# Meal Analysis Flow

Meal Analysis is handled by backend services.

Current prototype flow:

```text
Flutter uploads meal image through backend API
    ↓
Backend validates image and user
    ↓
Backend analyzes meal image
    ↓
Backend stores meal image in Firebase Storage
    ↓
Backend stores the completed or failed analysis in Firestore
    ↓
Backend returns detected foods, estimated calories, nutrition summary, and risk level
```

Rules:

- Flutter does not upload meal images directly to Firebase Storage.
- Flutter does not call AI providers directly.
- Meal analysis is informational and non-diagnostic.
- Calorie estimates are approximate. Risk level is always `UNKNOWN` and detected food confidence is always `null`.

---

# Forbidden Patterns

Reject code changes that introduce:

- Business logic inside Flutter screens or widgets.
- Direct Flutter-to-Firestore communication.
- Direct Flutter-to-Firebase Storage communication.
- AI logic inside Flutter.
- AI provider calls from Flutter.
- AI prompt construction inside Flutter.
- OCR or biomarker extraction logic inside Flutter.
- Health score calculation inside Flutter.
- Health alert generation inside Flutter.
- Report insight generation inside Flutter.
- Trend calculation as source of truth inside Flutter.
- Backend business rules inside controllers.
- Firestore access inside controllers.
- Firebase Storage access inside controllers.
- Direct Firebase access from AI modules.
- Hardware writing directly to Firestore.
- Gateway tokens stored in Flutter.
- One large God service that owns unrelated workflows.
- Circular dependencies between features.

---

# Implementation Rule

Before implementing any feature:

1. Read the related file in `shared/domain/` if it exists.
2. Read the related API contract in `shared/api-contracts/`.
3. Read the related DTO specs in `shared/dto-specs/`.
4. Confirm the feature's Firebase structure in `docs/FIREBASE_STRUCTURE.md` if it stores data.
5. Confirm the endpoint group in `docs/API_STRUCTURE.md`.
6. Then start coding.

---

# Summary

RepoCare architecture is designed to keep responsibilities separated:

- Flutter displays and calls APIs.
- Spring Boot owns business logic and Firebase access.
- Firebase stores infrastructure data.
- AI works through backend retrieval and provider boundaries.
- Hardware sends data through backend ingestion APIs.
- All user-facing health outputs remain informational and non-diagnostic.
