# RepoCare Firebase Structure

This document defines the official Firebase structure for RepoCare.

Firebase is considered infrastructure only.

All Firestore, Firebase Storage, and authorization-related data access must go through the Spring Boot backend using Firebase Admin SDK.

Flutter must never access Firestore or Firebase Storage directly.

Hardware must never write directly to Firestore.

AI modules must never read raw Firestore documents directly.

---

# Authentication

Authentication is handled by Firebase Authentication.

Flutter is responsible only for user-facing authentication operations:

- Register
- Login
- Password reset
- Firebase ID Token retrieval

After successful authentication, Flutter sends the Firebase ID Token with every protected backend request.

## Authentication Flow

```text
Flutter
    │
    ▼
Firebase Authentication
    │
    ▼
Firebase ID Token
    │
    ▼
Spring Boot Backend
    │
    ▼
Firebase Admin SDK
    │
    ▼
Firestore / Firebase Storage
```

## Authentication Rules

- Flutter authenticates users using Firebase Authentication.
- Flutter sends the Firebase ID Token with every protected user-facing request.
- Spring Boot backend verifies every token before accessing user data.
- Spring Boot backend owns authorization and business validation.
- Flutter never accesses Firestore directly.
- Flutter never accesses Firebase Storage directly.

---

# Optional Gateway Authentication

The primary RepoCare Band path uses BLE through authenticated Flutter APIs. If optional Raspberry Pi, gateway, or trusted bridge ingestion is implemented, those devices do not use Firebase user authentication.

Hardware ingestion uses backend-controlled gateway authentication.

Recommended header:

```text
X-Gateway-Token: <Gateway Token>
```

Rules:

- Gateway tokens are issued and managed by the backend.
- Gateway tokens must never be stored in Flutter.
- Gateway tokens must never be committed to GitHub.
- Hardware must never receive Firebase service account credentials.
- Hardware must communicate only through backend ingestion APIs.
- Backend maps gateway and device identifiers to the correct user.

---

# Firestore Collection Naming Rule

Firestore collection names must use **camelCase**.

Official collections:

```text
users
healthProfiles
medicalReports
reportInsights
mealAnalyses
devices
gateways
sensorReadings
healthAlerts
chatSessions
mayoKnowledgeChunks
healthSummary
```

`gateways` is reserved for optional/future gateway integration. There is no `trends` collection in v1; Trends is computed from source data. Notification registrations are embedded in `users/{uid}` and do not have a separate collection.

Rules:

- Do not use snake_case collection names.
- Do not expose Firestore document structures through public APIs.
- Every user-owned document must include the owner's Firebase UID.
- System-owned shared knowledge collections are not user-owned documents and do not require a Firebase UID when their section explicitly says so.
- Every document must contain timestamps where applicable.
- Backend DTOs are the only objects exposed to Flutter.
- Firestore is not the API contract.

---

# Firestore Collections

## users

Stores account-related information and small internal account-scoped metadata.

This collection contains identity/account status data plus the bounded internal notification-registration list described below.

It does not store detailed health profile data.

Example fields:

```text
uid
email
displayName
photoUrl
profileCompleted
notificationRegistrations[]
createdAt
updatedAt
```

Representative internal `notificationRegistrations[]` item:

```text
installationId
fcmToken
platform
createdAt
updatedAt
```

Rules:

- Created or updated by backend services after Firebase Authentication.
- Used to determine whether onboarding is completed.
- Does not store medical reports, biomarkers, health scores, sensor readings, or AI insights.
- `notificationRegistrations` is an internal bounded list used for FCM delivery, with at most five installations per user.
- `installationId` is an opaque app-installation identifier, not a Firebase UID, RepoCare health-device ID, or wearable ID.
- The same `installationId` is upserted when its token changes: replace the token, update platform when applicable and `updatedAt`, preserve `createdAt`, and do not create duplicates.
- A new installation is added while fewer than five entries exist. At five entries, evict oldest `updatedAt`, then oldest `createdAt`, then lexical `installationId`, before adding the new entry.
- Flutter registers and removes installations only through authenticated notification APIs and never writes this field directly.
- Auth, Profile, and notification-registration writes must preserve unrelated fields in the user document. Adding or updating account metadata must not erase `notificationRegistrations`.
- FCM tokens are backend-managed delivery metadata and must never be returned by APIs or logged in full.
- The backend conditionally removes an entry only when FCM returns `UNREGISTERED`; cleanup matches the failing stored token/registration and must not delete a newer refreshed token. Ambiguous failures retain the registration.

---

## healthProfiles

Stores the user's editable health information.

This collection contains information entered directly by the user during onboarding or profile updates.

It does not store AI-generated insights, dashboard summaries, report results, or derived health data.

Example fields:

```text
uid
age
gender
heightCm
weightKg
chronicConditions
healthGoals
allergies
medications
updatedAt
```

Rules:

- One health profile belongs to one authenticated user.
- Backend validates all profile updates.
- Flutter reads and updates this data only through backend APIs.
- Health calculations must not be performed directly by Flutter.

---

## medicalReports

Stores uploaded laboratory reports together with extracted biomarkers, internal raw extraction data, processing status, and report metadata.

Each document represents one physical medical report uploaded by one user.

The collection serves as the primary source of structured laboratory data within RepoCare.

Example fields:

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

`selectedReportType` stores the user-selected upload expectation. Allowed values are:

```text
CBC
LFT
KFT
LIPID_PROFILE
BLOOD_GLUCOSE
MIXED
```

`detectedReportTypes[]` stores backend-confirmed supported panels. Allowed values inside this list are only:

```text
CBC
LFT
KFT
LIPID_PROFILE
BLOOD_GLUCOSE
```

`MIXED` must never appear inside `detectedReportTypes[]`.

The public API may retain the field name `reportType`, but Firestore structure is internal and not the API contract.

## Report Status Values

Internal lifecycle values may include:

```text
UPLOADING
PROCESSING
COMPLETED
FAILED
UNSUPPORTED
DELETED
```

API-visible values are:

```text
PROCESSING
COMPLETED
FAILED
UNSUPPORTED
```

Rules:

- `DELETED` is not returned by the API because reports are hard deleted.
- `UPLOADING` is an internal lifecycle state and should not be returned to Flutter.
- `COMPLETED` means safe supported structured medical data was persisted successfully.
- `UNSUPPORTED` means readable/processable content did not contain sufficient evidence for any supported v1 panel.
- `FAILED` means a technical, processing, persistence, or readability failure prevented reliable processing or classification.
- Users may only access reports that belong to their own Firebase UID.
- Original uploaded files remain stored in Firebase Storage unless the report is deleted.
- Raw extracted text and extraction provenance are not exposed directly to Flutter.

---

## Biomarker Structure

Each report stores all extracted biomarkers directly inside the medical report document.

Firestore subcollections are intentionally not used for biomarkers.

Each biomarker contains:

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

Biomarker flag values:

```text
LOW
NORMAL
HIGH
```

`valueComparator` stores the patient result comparator:

```text
EQ
LT
LTE
GT
GTE
```

Exact numeric results use `EQ`. Bounded results preserve their operator while `value` remains numeric. If `value` is null, `valueComparator` is null.

Rules:

- Missing biomarkers may be stored as null values to preserve a consistent schema across supported report types.
- Do not store bounded results such as `>60` as strings; store `value = 60` and `valueComparator = GT`.
- `valueComparator` describes the patient result and `referenceRule` describes the reference rule. Do not merge them.
- Schema completion applies only to backend-detected panels.
- The user-selected report type must never create null-filled biomarkers for an undetected panel.
- Biomarkers remain one flat embedded array; do not persist nested `panels[]` in v1.
- Do not persist `isMixed`; it is derived from `detectedReportTypes.size > 1`.
- Raw extracted text is preserved for future processing improvements and debugging.
- Raw extracted text is not exposed directly to Flutter.
- Firestore document structures are never exposed through public APIs.
- All communication uses backend DTOs.

---

## reportInsights

Stores backend-generated insights related to processed medical reports.

This collection contains derived, non-diagnostic explanations and report-level summaries generated from structured biomarkers.

It does not store raw AI provider responses as the main source of truth.

Example fields:

```text
uid
reportId
summary
abnormalFindings
recommendedFollowUp
riskLevel
generatedAt
updatedAt
```

`riskLevel` is a transitional compatibility field currently consumed by main and the active AI branch. The approved target Report Insight shape removes it, but deletion requires a coordinated implementation and data migration pass.

Rules:

- This collection is generated and updated by backend services only.
- Flutter must never write directly to this collection.
- Insights must remain non-diagnostic.
- Each insight must reference the related medical report.
- Insights must be based on structured biomarkers, not raw Firestore documents.
- AI provider details must not be hardcoded into the collection design.

---

## mealAnalyses

Stores meal image analysis and nutrition information.

Each document represents one meal analysis request submitted by a user.

Meal analysis is handled as a direct request-response workflow in the current prototype.

Example fields:

```text
uid
mealId
mealName
imagePath
status
detectedFoods
estimatedCalories
nutritionSummary
riskLevel
createdAt
updatedAt
```

Status values:

```text
COMPLETED
FAILED
```

Risk level values:

```text
LOW
MEDIUM
HIGH
UNKNOWN
```

Rules:

- Original meal images are stored in Firebase Storage.
- Backend performs image analysis and stores the structured result.
- Flutter uploads meal images through backend APIs only.
- Flutter must never upload directly to Firebase Storage.
- Flutter must never call AI providers directly.
- Meal analysis results are informational and non-diagnostic.
- Storage paths are never exposed as public API response fields.

---

## devices

Stores connected devices, gateway-linked devices, Flutter BLE devices, and optional external API sources.

A device represents a physical sensor, wearable source, gateway-connected source, or external API source that can provide readings.

Example fields:

```text
uid
deviceId
deviceName
deviceType
connectionSource
gatewayId
status
batteryLevel
lastSyncAt
createdAt
updatedAt
```

Device type values:

```text
REPOCARE_BAND
HEART_RATE_SENSOR
OXIMETER
GSR_STRESS_SENSOR
GLUCOSE_API_SOURCE
UNKNOWN_DEVICE
```

Connection source values:

```text
RASPBERRY_PI_GATEWAY
FLUTTER_BLE
EXTERNAL_API
MANUAL_TEST
UNKNOWN
```

Device status values:

```text
CONNECTED
SYNCED
DISCONNECTED
LOW_BATTERY
UNKNOWN
```

Rules:

- Every device belongs to one authenticated user.
- Backend owns device registration, validation, ownership, and status updates.
- Flutter may request device registration through backend APIs.
- Flutter must never write device records directly to Firestore.
- Gateway-linked devices must be validated by the backend.
- Device records must not expose device secrets, gateway tokens, credentials, or external API secrets.
- Device data is informational and non-clinical.

---

## gateways — FUTURE / OPTIONAL

Reserved for Raspberry Pi or gateway device metadata if the optional gateway path is implemented.

Gateways are trusted bridge devices that send sensor readings to the backend through hardware ingestion APIs.

Example fields:

```text
gatewayId
uid
displayName
status
tokenHash
linkedDeviceIds
lastSeenAt
createdAt
updatedAt
```

Gateway status values:

```text
ACTIVE
INACTIVE
BLOCKED
UNKNOWN
```

Rules:

- Gateway tokens must be stored as hashes or backend-managed secrets, not plaintext when possible.
- Gateway tokens must never be exposed to Flutter.
- Gateway tokens must never be sent to AI modules.
- Gateway tokens must never be committed to GitHub.
- Hardware must never receive Firebase service account credentials.
- Backend validates every gateway request before accepting readings.
- Backend maps gateway and device identifiers to the correct user.
- Unknown or unauthorized gateways must be rejected.

---

## sensorReadings

Stores backend-validated/normalized readings received from Flutter BLE, optional gateway hardware, external API sources, or manual prototype testing. Avoid retaining an unbounded raw BLE stream; exact processed retention and aggregation strategy is implementation-time Sensor Readings work.

Example fields:

```text
uid
readingId
deviceId
readingType
value
unit
quality
recordedAt
receivedAt
source
syncBatchId
metadata
createdAt
```

Supported reading types:

```text
heartRate
spo2
bodyTemperature
stressLevel
glucose
```

Common units:

```text
heartRate -> bpm
spo2 -> percent
bodyTemperature -> celsius
stressLevel -> score
glucose -> mg/dL
```

Quality values:

```text
VALID
SUSPECT
INVALID
UNKNOWN
```

Source values:

```text
RASPBERRY_PI_GATEWAY
FLUTTER_BLE
EXTERNAL_API
MANUAL_TEST
UNKNOWN
```

Rules:

- Sensor readings may arrive asynchronously or in batches.
- Raspberry Pi and gateway readings must use backend hardware ingestion APIs.
- Flutter BLE readings may use user-facing sensor reading APIs when approved.
- Backend validates and normalizes readings before storage.
- Backend owns reading quality evaluation.
- `INVALID` readings must not be used as valid Health Summary, Trends, Health Alert, or AI evidence.
- Flutter must never assign reading quality as the source of truth.
- Sensor data is used for trends, health summaries, alerts, and AI context.
- Sensor data must not be treated as clinical-grade monitoring.
- Glucose readings must not be used for insulin decisions inside RepoCare.
- Raw hardware packets must not be exposed directly to Flutter.
- Hardware must never write directly to Firestore.

---

## healthAlerts

Stores backend-generated health alerts and notification-like messages.

This collection contains informational alerts generated by backend services from approved processed source facts. Medical Report generation, deduplication, and lifecycle reconciliation are implemented; Profile, Device, Sensor Reading, and Meal Analysis triggers are defined for later source-owner integration.

Flutter does not create health alerts.

Flutter may only read alerts through backend APIs and request simple status changes such as marking an alert as read or dismissed.

Example fields:

```text
uid
alertId
reasonCode
title
message
severity
sourceType
sourceId
status
createdAt
readAt
dismissedAt
updatedAt
```

Severity values:

```text
LOW
MEDIUM
HIGH
```

Status values:

```text
UNREAD
READ
DISMISSED
```

Source type values:

```text
SYSTEM
PROFILE
MEDICAL_REPORT
SENSOR_READING
DEVICE
MEAL_ANALYSIS
```

Rules:

- Health alerts belong to exactly one authenticated user.
- Health alerts are generated by backend services only.
- Flutter must never create alerts directly.
- Flutter must never write directly to this collection.
- Flutter manages alert status only through backend APIs.
- Dismissed alerts are hidden from the default alerts list.
- Health alerts are informational and non-diagnostic.
- Alert severity is application-level priority, not clinical emergency severity.
- Allowed source types are `SYSTEM`, `PROFILE`, `MEDICAL_REPORT`, `SENSOR_READING`, `DEVICE`, and `MEAL_ANALYSIS`. `REPORT_INSIGHT` and `HEALTH_SUMMARY` are not v1 alert sources.
- Approved active reason codes are `ABNORMAL_BIOMARKER`, `REPORT_PROCESSING_FAILED`, and `REPORT_UNSUPPORTED`.
- Catalog-ready future reason codes are `PROFILE_INCOMPLETE`, `DEVICE_LOW_BATTERY`, `DEVICE_DISCONNECTED`, `SENSOR_SYNC_STALE`, and `MEAL_HIGH_RISK`; their source triggers remain deferred.
- The simple v1 dedup identity is `uid + reasonCode + sourceType + sourceId`.
- LOW alerts are in-app only. MEDIUM and HIGH best-effort backend FCM push delivery is implemented; Flutter notification-client integration remains future work.
- FCM failure must not roll back or delete the persisted alert.
- Push display content is always generic and contains no health details. Its data payload may contain only `alertId`, `sourceType`, and `sourceId` routing identifiers.
- Deleting a Medical Report removes alerts with matching `sourceType = MEDICAL_REPORT` and `sourceId`. Retrying a FAILED report reconciles its stale failure alert before the new attempt.
- Do not design a complex anti-spam or delivery-tracking subsystem for v1.

---

## chatSessions

Stores AI conversation history and related context references.

Each document represents one chat session.

Example fields:

```text
uid
sessionId
title
createdAt
updatedAt
messages[]
contextReferences[]
```

Rules:

- AI responses must remain non-diagnostic.
- Chat history may reference reports, biomarkers, sensor summaries, meal analyses, health alerts, or health summary data.
- Raw Firebase documents must not be passed directly to AI modules.
- AI modules consume processed context through backend retrieval boundaries.
- AI provider details must not be hardcoded into the collection design.

---

## mayoKnowledgeChunks

Collection status: the production collection is selected by `REPOCARE_MAYO_COLLECTION`. Production uses
`mayoKnowledgeChunks_r2` (parser v2) by default since 2026-10-10; `mayoKnowledgeChunks` remains as rollback
(`REPOCARE_MAYO_COLLECTION=PRODUCTION`). See [DEPLOYMENT.md](DEPLOYMENT.md#environment-variables).
Explicit evaluation construction always uses `VERIFIED_R2` / `mayoKnowledgeChunks_r2` with an audited
**42,664-chunk** baseline. Both are
backend-managed, system-owned Mayo knowledge only, with no personal health data and no direct
Flutter access. Current embeddings are `gemini-embedding-2`, **1536** dimensions, searched with
`DOT_PRODUCT`; the embedding field is internal and is never returned through the API. Source/test/
section/version/page metadata preserve provenance. For selector status and integration boundaries,
see [AI Chat implementation](AI_CHAT_RAG_IMPLEMENTATION.md#phase-9-implemented-state-and-closure).

Stores cleaned, structured, chunked Mayo Clinic Laboratories knowledge together with retrieval metadata and embeddings used by the backend RAG system.

This is a system-owned shared knowledge collection.

It is not user-owned health data and does not require a user `uid`.

Expected fields:

```text
chunkId
source
sourceDocument
sourceVersion
testId
testName
section
chunkPart
pageStart
pageEnd
biomarkerCode
panel
text
contentHash
embeddingInputHash
embeddingModel
embeddingDimensions
embedding
createdAt
updatedAt
```

Field notes:

- `chunkId` is the stable identifier for one knowledge chunk.
- `source` identifies the source family. Expected value: `MAYO_CLINIC_LABORATORIES`.
- `sourceDocument` identifies the internal Mayo source document. Values are `STANDARD` and `INTERPRETIVE`.
- `sourceVersion` identifies the source catalog version/date used during ingestion and must support future re-indexing or replacement.
- `testId` is the Mayo laboratory test identifier when available.
- `testName` is the canonical Mayo test name.
- `section` is the logical source section, such as `USEFUL_FOR`, `CLINICAL_INFORMATION`, `INTERPRETATION`, `REFERENCE_VALUES`, `PATIENT_PREPARATION`, or `SPECIMEN_REQUIREMENTS`. This list is not exhaustive; ingestion may preserve additional recognized section names.
- `chunkPart` preserves ordering when one logical section is divided.
- `pageStart` and `pageEnd` provide traceability back to the source PDF when extraction can preserve reliable page information.
- `biomarkerCode` is an optional RepoCare canonical biomarker mapping. It must be nullable and populated only when mapping is known and verified.
- `panel` is an optional RepoCare supported panel mapping such as `CBC`, `LFT`, `KFT`, `LIPID_PROFILE`, or `BLOOD_GLUCOSE`. It must be nullable for Mayo tests outside RepoCare-supported report panels.
- `text` is cleaned source chunk text. It must preserve source meaning and must not be an AI-generated paraphrase used as the source of truth.
- `contentHash` is a deterministic fingerprint of the cleaned chunk content for duplicate detection, idempotent ingestion, change detection, and version/re-index support.
- `embeddingInputHash` is a deterministic fingerprint of the exact prepared text sent to the embedding provider. It is distinct from `contentHash`.
- `embeddingModel` records which embedding model generated the vector. Initial value: `gemini-embedding-2`.
- `embeddingDimensions` records the configured vector dimension for re-indexing and evaluation. Initial value: `1536`.
- `embedding` is a Firestore vector field generated from the prepared chunk input. It must not be stored as a JSON array, list, or string.
- `createdAt` and `updatedAt` follow the timestamp conventions used by the rest of the Firebase design.

Rules:

- This collection is backend-managed only.
- Flutter must never read it directly.
- Flutter must never write it.
- It is shared system knowledge, not user health data.
- AI providers do not receive raw Firestore documents.
- The backend retrieval layer reads required stored fields and builds controlled AI context.
- Internal Firestore document structure must not become a public API contract.
- Firestore document IDs or storage paths must not be exposed unnecessarily.
- Embeddings must not be returned to Flutter.
- Source text is not mixed with personal user health records.
- Personal health data must not be inserted into this collection.
- Updating the Mayo corpus must support safe re-ingestion and versioning.
- Old knowledge versions must not silently coexist in active retrieval unless intentionally supported.
- Ingestion should be idempotent where practical.
- Secrets must never be stored in knowledge documents.
- `mayoKnowledgeChunks` is not a replacement for the Medical Reports fallback-reference catalog.

The internal values `STANDARD`, `INTERPRETIVE`, and Mayo section names are knowledge metadata only. They are not public API enums.

---

## healthSummary

Stores aggregated health information generated by backend services.

This collection provides fast access for dashboards and AI context building without scanning all historical user data. It consumes the lightweight alert cache; it does not produce Health Alerts.

The backend computes this document on read: each `GET /api/v1/health-summary` recomputes the summary from current source truth (Profile, `COMPLETED` reports, active alerts), writes the snapshot and today's history item, and returns it. Source features do not call Health Summary. No event bus or queue is required. A failed computation or write keeps the previous complete document unchanged; a partial document is never written.

Document ID: the owner's Firebase UID.

Example fields:

```text
uid
healthScore
scoreBasis[]
overallStatus
attentionItems[]
latestSummary
latestReportId
latestReportDate
latestBiomarkers
activeAlerts
connectedDevices
lastSensorSync
scoreHistory[]
lastUpdated
```

Rules:

- This collection is generated and updated by backend services only.
- Flutter must never update this collection directly.
- This collection is read-only from the client perspective.
- If `latestBiomarkers` stores a Medical Reports biomarker value, it must preserve `valueComparator` and must not flatten bounded values into exact values.
- Health summary values are informational and non-diagnostic.
- Health summary is recomputed on each read; source features do not trigger updates.
- Health summary stores lightweight dashboard-ready data, not every raw reading.
- `healthScore` (user-facing name: Heart Health Score) follows `REPOCARE_HS_V1` in `shared/domain/health-summary.md`; it is `null` when unavailable and never stored as `0` for missing data.
- Only `COMPLETED` reports from the last 24 months (Asia/Riyadh) are score, status, and attention evidence; the latest report fields are not windowed.
- `latestBiomarkers` holds up to 5 highlights from the latest `COMPLETED` report only.
- `activeAlerts` holds only real persisted Health Alerts; no synthetic alerts are stored.
- `lastUpdated` is the time of the last successful snapshot generation.
- `scoreHistory` is a bounded list of approximately the latest 90 `{date, score, scoreVersion}` items using Asia/Riyadh calendar days, written only on days when the summary is computed. Same-day recalculation replaces the existing item; if today's score becomes `null`, today's item is removed. Points from different `scoreVersion` values are never compared: only the current version's item for today is replaced or removed, items of another version are kept unchanged (one date may hold one item per version), the list is ordered by date and keeps the latest 90 items across versions so older-version items age out, and consumers filter by `scoreVersion`. Stored items without a date, score, or version are dropped.
- `scoreBasis` (3 items: BMI, LIPIDS, GLUCOSE) and `attentionItems` are stored with the snapshot and returned in the public response. They never contain biomarker values. `scoreHistory` and `scoreVersion` stay internal.
- Do not create a separate Health Score history collection unless a later active implementation proves embedding unsafe.

---

# Firebase Storage

## Medical Reports

Original uploaded report files are stored using this path:

```text
users/{uid}/reports/{reportId}/original
```

Purpose:

- Preserve the original uploaded laboratory report.
- Allow users to view the original report later.
- Support future processing improvements.
- Support reprocessing without requiring another upload.

Rules:

- Flutter does not upload directly to this path.
- Spring Boot backend uploads files to Firebase Storage.
- Spring Boot backend validates ownership before returning access to a file.
- Storage paths are never exposed as public API response fields.

---

## Meal Images

Uploaded meal images are stored using this path:

```text
users/{uid}/meal-images/{mealId}/original
```

Purpose:

- Preserve the original meal image.
- Support analysis review.
- Support future improvements to meal analysis.

Rules:

- Flutter does not upload directly to this path.
- Backend validates the image before storing it.
- Backend owns the meal analysis workflow.
- Storage paths are never exposed as public API response fields.

---

## Mayo Knowledge Corpus

Original Mayo source PDFs used for the RAG knowledge base are stored using these system-owned paths:

```text
knowledge/mayo/{sourceVersion}/standard.pdf
knowledge/mayo/{sourceVersion}/interpretive.pdf
```

Purpose:

- Preserve the exact source PDFs used for one RAG knowledge version.
- Allow reproducible ingestion.
- Allow controlled rebuilding of the vector index.
- Preserve source/version traceability.

Rules:

- Flutter must never upload to these paths.
- Flutter must never access these paths directly.
- Backend/admin ingestion tooling owns these objects.
- These are shared system knowledge sources, not user uploads.
- Storage paths must not be exposed through public APIs.
- Source version must be recorded consistently between Firebase Storage and `mayoKnowledgeChunks`.
- Replacing source PDFs must create or use an explicit source version rather than silently overwriting provenance.
- Secrets are never stored with the files.

No Storage upload implementation is created in Phase 0.

---

# General Firebase Rules

- Never access Firestore directly from Flutter.
- Never access Firebase Storage directly from Flutter.
- Never expose Firestore document structures through public APIs.
- Never expose Firebase Storage paths through public APIs.
- Never expose gateway tokens, device secrets, API keys, or credentials.
- Always communicate using backend DTOs.
- Every user-owned document must include the owner's Firebase UID.
- System-owned shared knowledge documents such as `mayoKnowledgeChunks` are not user-owned data and do not require a user UID.
- Every document must contain timestamps where applicable.
- Medical report biomarkers must be embedded inside the corresponding `medicalReports` document.
- Firestore subcollections must not be used for biomarker storage.
- Business validation must always be performed by the backend.
- AI, OCR, biomarker extraction, health scoring, alert generation, sensor normalization, and insight generation must stay inside backend services.
- Personal health data must not be stored in the Mayo vector knowledge index.
- Mayo RAG does not replace deterministic Medical Reports reference or biomarker flag logic.
- Firebase service account files must never be committed to GitHub.
