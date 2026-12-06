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
reportInsights   (legacy: not written or read by Report Insights V1)
mealAnalyses
devices
gateways
sensorReadings
healthAlerts
chatSessions
mayoKnowledgeChunks
healthSummary
providerConnections   (Google Health; backend-only)
providerAccountLinks  (Google Health; backend-only)
oauthStates           (Google Health; backend-only, short-lived)
healthSamples         (Google Health; backend-only)
healthDailyMetrics    (Google Health; backend-only)
healthSessions        (Google Health; backend-only)
mayoCorpusMigrationBuilds   (operator tool output only; not app data)
glucoseReadings       (Glucose Intelligence; backend-only)
glucoseTreatments     (Glucose Intelligence; backend-only)
glucoseSources        (Glucose Intelligence; backend-only)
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

## medicalReports reads and indexes

Document ID: the `reportId` (upload creates the document with document ID = `reportId`).

Backend read patterns (`FirestoreMedicalReportReadRepository`):

| Read | Firestore access | Documents read |
|---|---|---|
| One report by ID (`findByUidAndReportId`) | `document(reportId).get()`; only if that is not an owned, API-visible report with that `reportId`: `where uid == ? and reportId == ? limit 1` | 1 (2 when not found) |
| Several reports by ID (`findByUidAndReportIds`) | one `getAll` of the document IDs; the same fallback query for each ID not found | one per distinct ID |
| Any COMPLETED report (`existsCompletedByUid`) | `where uid == ? and status == "COMPLETED" limit 1` | at most 1 |
| All of a user's reports (`findByUidOrderByUploadedAtDesc`) | `where uid == ?` with a field projection (`select`) that leaves out `rawExtractedText`; API-visible filter and `uploadedAt DESC` sort in Java | all of the user's reports, without their extracted text |
| Stale `PROCESSING` recovery (startup, then every 10 minutes) | `where status == "PROCESSING"`, then one guarded transaction per stale report | the reports currently processing |
| Stale `UPLOADING` cleanup (same schedule) | `where status == "UPLOADING"`, then one guarded delete transaction per stale document | the uploads currently in progress |

Rules:

- Every by-ID read checks `uid` before mapping a document. Another user's report, a missing report and a report with a non-API-visible status (`UPLOADING`, `DELETED`) all read as not found.
- Indexes: no composite index is needed. All queries use equality filters only, which Firestore serves from its automatic single-field indexes. Do not add single-field index exemptions for `uid`, `reportId` or `status` on this collection.
- The full-list read stays for callers that need every report: the Reports list API, Health Summary rebuild, Trends, and the chat lookups that choose reports in evidence order (`effectiveDate DESC, processedAt DESC, uploadedAt DESC, reportId ASC`). That order cannot be expressed as a Firestore `orderBy`, because `effectiveDate` is `reportDate` or else the Riyadh date of `uploadedAt`. An `uploadedAt`-bounded query would change which reports those lookups consider.

### Planned future work: bounded evidence-order report lookups (not implemented)

Goal: the chat lookups that take the newest COMPLETED reports in evidence order (latest report, newest with a result or panel among 20, name lookup among 50) read K reports instead of all of them. Deferred: it needs a data migration.

1. Field: store `effectiveDate` on every `medicalReports` document as a `yyyy-MM-dd` string: `reportDate` when present, else the Asia/Riyadh date of `uploadedAt`, else an explicit `null`. Same rule as `EvidenceReports.effectiveDate`. Write it wherever `reportDate` or `uploadedAt` is written (upload, extraction mutations), and always write `processedAt`, even as `null`. Firestore `orderBy` leaves out documents where the field is missing, so a missing field would hide a report.
2. Backfill: a one-off backend operator job sets `effectiveDate` (and `processedAt: null` where it is missing) on existing documents, in batches, idempotently. It logs counts only. Legacy `reportDate` values stored as Timestamps are converted with the same rule as `FirestoreDocumentMapper.toLocalDate`.
3. Index (composite, collection scope): `medicalReports`: `uid` ASC, `status` ASC, `effectiveDate` DESC, `processedAt` DESC, `uploadedAt` DESC, `reportId` ASC.
4. Query: `where uid == ? and status == "COMPLETED" orderBy effectiveDate desc, processedAt desc, uploadedAt desc, reportId asc limit K`. Firestore orders `null` below every value, so `DESC` puts nulls last, matching `EvidenceReports.ORDER`.
5. Order of rollout: write path, then backfill (verify no COMPLETED report lacks the field), then create the index and wait until it is `READY`, then ship the query. Never deploy the query before the index exists.

```text
gcloud firestore indexes composite create --project=<PROJECT_ID> --collection-group=medicalReports --query-scope=COLLECTION \
  --field-config=field-path=uid,order=ascending --field-config=field-path=status,order=ascending \
  --field-config=field-path=effectiveDate,order=descending --field-config=field-path=processedAt,order=descending \
  --field-config=field-path=uploadedAt,order=descending --field-config=field-path=reportId,order=ascending
```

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

## reportInsights (legacy / deprecated)

Report Insights V1 does not write or read this collection. Each insight is computed on read from the `COMPLETED` medical report and the backend knowledge base resource (`backend/src/main/resources/insights/biomarker-insights.json`); nothing is stored. See `shared/domain/report-insights.md`.

The development data contains no `reportInsights` documents. The legacy shape was:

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

Rules:

- Do not add new writers or readers for this collection.
- Deleting a medical report still removes any legacy `reportInsights` documents for that report.
- Flutter must never read or write this collection.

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
detectedFoods          (name, category, confidence: null)
estimatedCalories
nutritionSummary
mealNotes              (key, biomarker, flag, reportId, reportDate "yyyy-MM-dd", standardRange)
mealNotesVersion       (meal-notes table version, e.g. "v1"; null for FAILED)
mealNotesStatus        (EVALUATED | UNAVAILABLE | NOT_EVALUATED)
riskLevel              (ATTENTION | NO_ATTENTION | UNKNOWN, written at analysis time)
createdAt
updatedAt
```

Status values:

```text
COMPLETED
FAILED
```

Each detected food has `confidence: null` and a `category` from the fixed list in `shared/api-contracts/meal-analysis.md`. Meal notes are decided once, at analysis time, from `shared/domain/meal-notes.md` and the user's newest flagged report values, and stored as keys with their report reference; no note text is stored. The API derives `riskLevel` from `status`, `mealNotesStatus` and the notes still in the current table. Documents written before meal notes have no `category`, `mealNotes`, `mealNotesVersion` or `mealNotesStatus`; they are read with `category: null`, no notes and `riskLevel` `NO_ATTENTION` (`UNKNOWN` when `FAILED`). A note's kind (`LIMIT` / `POSITIVE`) comes from the current table, not the document. Documents written during table v1 may store `riskLevel: "NO_NOTES"` or an `IRON_FOODS_HEMOGLOBIN` note; the API ignores the stored `riskLevel` and leaves that note out. The user's optional `notes` text is sent to the AI as untrusted context and is not stored.

Known limitation (chat meal read): AI Chat reads recent meals with the existing meals list query, `whereEqualTo("uid", uid)` with no order or limit, then keeps the COMPLETED meals of the last 7 days (at most 10) in memory. It therefore reads every meal document of the user. The proper fix is a composite index on `mealAnalyses` (`uid` ASC, `createdAt` DESC) and a query with `orderBy("createdAt", DESC)` plus `limit`; it is not created yet (no new composite indexes before the freeze).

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

Reads and indexes (`FirestoreDeviceReadRepository`):

- Document ID: the `deviceId` (registration creates the document with document ID = `deviceId`).
- One device by ID (`findByUidAndDeviceId`, used by `GET /api/v1/devices/{deviceId}` and sensor reading submission): `document(deviceId).get()`; only if that is not an owned device with that `deviceId`: `where uid == ? and deviceId == ? limit 1`. One document read (two when not found). `uid` is checked before a document is mapped; another user's device reads as not found.
- Registration duplicate check (`existsByUidAndDeviceTypeAndConnectionSource`): `where uid == ? and deviceType == ? and connectionSource == ? limit 1`. At most one document read.
- Device list (`findByUidOrderByUpdatedAtDesc`, used by the Devices list API and the Health Summary rebuild): `where uid == ?`, `updatedAt DESC` sort in Java. Reads every device of the user.
- Indexes: no composite index is needed (equality filters only).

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

Document ID: `reading_<random UUID>` for a submission without `clientReadingId`. With `clientReadingId` (2026-11-26, review finding SD-1) it is `reading_` + the SHA-256 hex of `uid`, `readingType` and `clientReadingId`, created inside a transaction that first reads that one document: a repeat finds it and writes nothing. No query and no new index.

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
- Deleting a Medical Report removes alerts with matching `sourceType = MEDICAL_REPORT` and `sourceId`, before and again after the report document is deleted; alert reconciliation also removes an alert it just created when the report no longer exists. Retrying a FAILED report reconciles its stale failure alert before the new attempt.
- Do not design a complex anti-spam or delivery-tracking subsystem for v1.

## healthAlerts reads and writes

Document ID: the `alertId` (generated alerts are created with document ID = the deterministic dedup id).

| Access | Firestore access | Documents read |
|---|---|---|
| Alerts list (`findByUid`) | `where uid == ?`, filters and `createdAt DESC` sort in Java | all of the user's alerts |
| One alert (`findByUidAndAlertId`) | `document(alertId).get()`; only if that is not an owned, valid alert with that `alertId`: `where uid == ? and alertId == ? limit 1` | 1 (2 when not found) |
| Status change (`updateStatus`) | one transaction: read the alert, check owner and `reasonCode`, apply the transition table, write `status`, `readAt`, `dismissedAt`, `updatedAt` | 1 |
| Source cleanup (`deleteByUidAndSourceExceptReasonCodes`) | `where uid == ? and sourceType == ? and sourceId == ?`, then delete the matching non-retained reasons | that source's alerts only |

All queries use equality filters only and need no composite index.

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
  messageId
  role                 USER | ASSISTANT | SYSTEM
  content
  contextReferences[]
  createdAt
  scope                optional, USER messages only, internal (never returned by the API)
    contextType
    contextId          reportId, only when ownership-verified in that turn
    canonicalCodes[]
    sourceType
    purpose
    nameLookup         true when the message was a typed report name (never sent to an AI provider); false otherwise; absent on older messages
    responseStyle      SIMPLER | SHORTER | MORE_DETAIL on a rephrase follow-up (purpose keeps the regenerated route); absent otherwise and on older messages
    safetyResponse     EMERGENCY | SELF_HARM | MEDICATION_DECISION | MEDICAL_FALLBACK | NON_HEALTH when the turn got a fixed safety or decline text; absent otherwise and on older messages
contextReferences[]
```

`scope` is the resolved scope of a USER turn, used only for follow-ups in the same session (see
`shared/domain/ai-chat.md`, Follow-ups and Conversation Memory). It is backward compatible: older messages have none.
`responseStyle` and `safetyResponse` (E3) are written only when set, so other turns keep the earlier shape.

Rules:

- AI responses must remain non-diagnostic.
- Chat history may reference reports, biomarkers, sensor summaries, meal analyses, health alerts, or health summary data.
- Raw Firebase documents must not be passed directly to AI modules.
- AI modules consume processed context through backend retrieval boundaries.
- AI provider details must not be hardcoded into the collection design.

Reads and indexes (`FirestoreChatSessionRepository`):

- Document ID: the `sessionId` (create uses a Firestore-generated ID and stores it as `sessionId`).
- One session by ID (`findByUidAndSessionId`): `document(sessionId).get()`; only if that is not an owned session with that `sessionId`: `where uid == ? and sessionId == ? limit 1`. One document read (two when not found). `uid` is checked before a document is mapped; another user's session reads as not found.
- Session list (`findByUidOrderByUpdatedAtDesc`): `where uid == ?`, `updatedAt DESC` sort in Java. It reads every session of the user, messages included.
- Sending a chat message reads the session once, outside the transaction, and the history comes from that read. `appendExchange` reads it again inside its transaction to apply the capacity checks to the latest state.
- Indexes: no composite index is needed (equality filters only).
- Size: all messages are embedded in the session document, and Firestore limits a document to 1 MiB. `ChatSessionCapacityPolicy` caps a session at 100 stored messages and 262,144 UTF-8 bytes of message content. Per-message metadata (IDs, timestamps, `contextReferences`, `scope`) is not counted against that cap.
- The session list needs `lastMessagePreview`, which comes from the last element of `messages[]`. A Firestore field projection (`select`) cannot return one array element, so the list still loads every session's messages.

### Planned future work: messages subcollection (not implemented)

Goal: a session document stays small whatever the conversation length, a chat message reads and writes only what it needs, and the session list stops loading message arrays. Deferred: it needs a data migration.

1. Structure: `chatSessions/{sessionId}/messages/{messageId}`, one document per message with the current message fields plus `uid` and a per-session sequence number `seq`. The session document keeps `uid`, `sessionId`, `title`, `createdAt`, `updatedAt`, `contextReferences`, and new counters and summary fields: `messageCount`, `contentBytes` (UTF-8 bytes of message content, what the capacity policy counts) and `lastMessagePreview` (the trimmed, truncated last message content, written with each exchange).
2. Writes: `appendExchange` reads only the session document in its transaction, checks capacity from `messageCount` and `contentBytes`, creates the two message documents with `seq` n+1 and n+2, and updates the counters, `lastMessagePreview`, `title` and `updatedAt`. The capacity limits stay the same.
3. Reads:
   - Chat history: `messages` `orderBy seq desc limit 8`, which also covers the 8-message report-name window.
   - `GET /api/v1/ai-chat/sessions/{sessionId}`: `orderBy seq asc`, at most 100 messages under the capacity policy.
   - Session list: session documents only, with the preview taken from `lastMessagePreview`.
   - Session delete also deletes its `messages` documents.
4. Indexes: none composite. A single-collection `orderBy seq` inside one session's subcollection uses the automatic single-field index.
5. Migration: dual read. A session without `messageCount` is read from the embedded `messages[]` as today. A backfill job (or the next append, inside its transaction) moves embedded messages into the subcollection, sets the counters and preview, and removes `messages[]`. Ship the read-both code first, then backfill, then remove the embedded read path.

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
- `scoreHistory` is a bounded list of approximately the latest 90 `{date, score, scoreVersion}` items using Asia/Riyadh calendar days, written only on days when the summary is computed. The snapshot is written in one transaction that reads the stored `scoreHistory` again and merges today's item into it, so two rebuilds on either side of Riyadh midnight keep both days (review finding HS-2). Same-day recalculation replaces the existing item; if today's score becomes `null`, today's item is removed. Points from different `scoreVersion` values are never compared: only the current version's item for today is replaced or removed, items of another version are kept unchanged (one date may hold one item per version), the list is ordered by date and keeps the latest 90 items across versions so older-version items age out, and consumers filter by `scoreVersion`. Stored items without a date, score, or version are dropped.
- `scoreBasis` (3 items: BMI, LIPIDS, GLUCOSE) and `attentionItems` are stored with the snapshot and returned in the public response. They never contain biomarker values. `scoreHistory` and `scoreVersion` stay internal.
- Do not create a separate Health Score history collection unless a later active implementation proves embedding unsafe.

---

---

# Google Health Collections

The six collections below back the Google Health integration (Devices feature). All of them are backend-only: Flutter never reads or writes them, and the backend exposes only DTOs through `/devices/google-health/*` and `/sensor-readings/daily|samples|sessions`.

The full design, decisions, and rationale are in [GOOGLE_HEALTH_INTEGRATION_DESIGN.md](GOOGLE_HEALTH_INTEGRATION_DESIGN.md) (§8 Firestore design, §16 implementation notes). Repository classes live in `firebase/repository/`, document records in `firebase/document/`.

Common rules for these collections:

- Every document is owned by one user and carries `uid`, except `mayoCorpusMigrationBuilds`, which has no user owner.
- Health values are stored as plain, readable fields. Only refresh tokens and PKCE verifiers are encrypted (see below).
- Composite indexes are created in the Firebase console, not in this repository. Required indexes are listed in the design (§8.7).
- No TTL policy is configured by the code. See each section.

## providerConnections

Backend-only link between a RepoCare user and an external health-data provider: `GOOGLE_HEALTH` and `NIGHTSCOUT`.

For `NIGHTSCOUT`: `providerUserId` is the site host; `encryptedSession` holds the
sealed site host and access key (AES-256-GCM, `REPOCARE_NIGHTSCOUT_TOKEN_KEYS`, bound to the uid); the fenced sync
lease (`syncLease`, `syncLeaseSequence`, `nextSyncAt`, `syncFailureCount`, `lastSyncAttemptAt`) and
`metrics.glucose` describe synchronization. Background sync needs the composite index
`provider ASC, status ASC, nextSyncAt ASC`. Disconnect deletes the session and lease and keeps glucose data.

Document ID: `{uid}_{provider}` (for example `{uid}_GOOGLE_HEALTH`).

Example fields:

```text
uid
provider                  GOOGLE_HEALTH
status                    CONNECTED | NEEDS_REAUTH | DISCONNECTED
statusReason
providerUserId            provider's stable account id
legacyUserId
grantedScopes[]
encryptedRefreshToken     { keyId, iv, ciphertext }
pairedWearables[]         { displayName, deviceType, batteryLevel, lastSyncTime }
metrics                   map: <metricKey> -> { availability, sourceFamily, syncedThrough, reconciledThrough,
                          lastAttemptAt, lastSuccessAt, lastError, lastPointCount }
syncLease                 { owner, expiresAt }
dataDeletion              { status, requestedAt, completedAt, deletedDocuments }
lastSyncAt
lastSyncResult
connectedAt
disconnectedAt
createdAt
updatedAt
```

Availability values (`metrics.<key>.availability`): `UNKNOWN`, `HAS_DATA`, `NO_DATA`, `NOT_GRANTED`, `UNSUPPORTED`, `ERROR`.

Data deletion status values: `NONE`, `RUNNING`, `DONE`, `FAILED`.

Rules:

- The refresh token is the only secret here. It is encrypted with AES-256-GCM under a backend key ID, and its associated data binds it to the user and provider. The ciphertext is removed on disconnect and on `NEEDS_REAUTH`. It is never returned by any API.
- `syncLease` serializes synchronization per user. It expires after a short period and is removed on disconnect. A Google Health sync renews it before every chunk and stops when another owner (for example a data deletion) holds it (review finding GH-3).
- Partial updates touch only the fields they own. A rotated refresh token is written in a transaction only while `status` is still `CONNECTED`, so a sync running concurrently cannot restore a token removed by a disconnect (review finding GH-5).
- Indexes: none needed. All access is by document ID.
- TTL: none.

## providerAccountLinks

Enforces one Google Health account per RepoCare user, and one RepoCare user per Google Health account.

Document ID: `{provider}_{providerUserId}` (for example `GOOGLE_HEALTH_{providerUserId}`).

Example fields:

```text
uid
provider
providerUserId
createdAt
```

Rules:

- Created in a transaction during the OAuth callback. If the account is already linked to another `uid`, the new authorization is rejected.
- Deleted on disconnect, and only if it belongs to the same `uid`.
- Not encrypted. The provider user id appears in the document ID, so this collection stays backend-only.
- Indexes: none needed. TTL: none.

## oauthStates

Short-lived, single-use state for the Google Health connect and callback flow.

Document ID: SHA-256 hex digest of the OAuth `state` value. The raw state is never stored.

Example fields:

```text
uid
provider                  GOOGLE_HEALTH
encryptedCodeVerifier     { keyId, iv, ciphertext }   // PKCE verifier
createdAt
expiresAt                 // createdAt + state TTL (default 10 minutes)
```

Rules:

- The PKCE verifier is encrypted with AES-256-GCM. Its associated data binds it to the user and the PKCE purpose.
- The callback consumes the state in a transaction and deletes the document. A state can be used only once.
- A consumed state is deleted in the same transaction that validates it; no `consumedAt` field is stored.
- Expired states that were never used are removed only by a Firestore TTL policy on `expiresAt`. That policy is a console setting owned by the backend owner, listed in the deployment checklist (`docs/DEPLOYMENT.md`).
- Indexes: none needed. TTL: required (console policy on `expiresAt`).

## healthSamples

Full-resolution Google Health samples, stored as one document per data type, user, source, and time bucket (design G6). Each document holds parallel numeric arrays instead of one document per sample.

Document ID: `{uid}_{source}_{dataType}_{bucketStartUtc yyyyMMddHH}`, with `_p{n}` for additional parts when a bucket is dense (for example `{uid}_GOOGLE_HEALTH_heart-rate_2026111508_p2`).

Example fields:

```text
uid
source                    GOOGLE_HEALTH
dataType                  for example heart-rate, steps, oxygen-saturation
unit
origin                    WEARABLE | PHONE | MANUAL | DERIVED | OTHER | MIXED
bucketStart, bucketEnd    UTC timestamps
bucketSize                PT1H | P1D
utcOffset
part                      1..n
t[]                       offset in seconds from bucketStart
v[]                       value
d[]                       duration in seconds (interval types only)
o[]                       per-point origin (present only when origins are mixed)
pointCount, min, max, avg, sum
provenance[]              { platform, deviceDisplayName, recordingMethod }
syncedAt
schemaVersion
```

Rules:

- A document holds at most 4,000 points. Denser buckets continue in `_p2`, `_p3`, and so on.
- A sync rebuilds each bucket from the provider response for its window, so re-running a sync overwrites the same documents and never appends duplicates.
- Stored values are not encrypted. Access is backend-only.
- Indexes (console): `uid` ASC, `source` ASC, `dataType` ASC, `bucketStart` ASC. Single-field index exemptions for `t`, `v`, `d`, `o`, and `provenance` are console settings, listed in the deployment checklist (`docs/DEPLOYMENT.md`).
- TTL: none. Full resolution is kept (see the design §8.3 for a possible later compaction).
- Deleted by Google Health data deletion (all `source = GOOGLE_HEALTH` documents for the user) and replaced within the sync window.

## healthDailyMetrics

One daily value set per user, source, metric, and civil day.

Document ID: `{uid}_{source}_{metric}_{yyyy-MM-dd}` (metric is the catalog key). The `date` field is stored as the provider's civil date string.

Example fields:

```text
uid
source                    GOOGLE_HEALTH
metric                    catalog key, for example resting_heart_rate
date                      yyyy-MM-dd (user's local day as reported by the provider)
utcOffset
origin
value
unit
values                    map of numeric summaries, for example avg, min, max
labels                    map of short string labels
isFinal                   true once the day is older than the re-fetch lookback
syncedAt
schemaVersion
```

Rules:

- Daily values are upserted. A day that the provider later deletes stays until the user deletes Google Health data.
- Trends applies its Asia/Riyadh rule when it reads these values.
- Indexes (console): `uid` ASC, `source` ASC, `metric` ASC, `date` ASC.
- Encryption: none. TTL: none.
- Deleted by Google Health data deletion.

## healthSessions

Sleep and exercise sessions from Google Health.

Document ID: `{uid}_{source}_{sessionType}_{externalId}`. When the provider gives no external id, the start time in epoch seconds is used. The external id is sanitized: any character outside letters, digits, `_`, and `-` is replaced with `_`.

Example fields:

```text
uid
source                    GOOGLE_HEALTH
sessionType               SLEEP | EXERCISE
externalId
origin
startTime, endTime        UTC timestamps
utcOffset
durationMinutes
providerUpdatedAt
summary                   map; sleep: totalMinutes, stages, efficiency, isMainSleep, isNap;
                          exercise: activityType, calories, distanceMeters, steps, avgHeartRate
labels                    map of short string labels
stages[]                  { stage, startOffsetSeconds, durationSeconds }
provenance                { platform, deviceDisplayName, recordingMethod }
syncedAt
schemaVersion
```

Rules:

- A sync replaces the sessions in its window: sessions the provider no longer returns are deleted, which handles edited timestamps.
- Indexes (console): `uid` ASC, `source` ASC, `sessionType` ASC, `startTime` DESC (range reads), and `uid` ASC, `source` ASC, `sessionType` ASC, `startTime` ASC (sync replacement).
- Encryption: none. TTL: none.
- Deleted by Google Health data deletion.

## mayoCorpusMigrationBuilds

Operator tool output. It is not app data.

This collection is the state ledger for the Mayo blue-green migration command (`MayoBlueGreenMigrationCommand`). It records one corpus build: source and target collection, embedding identity, counters, state, timestamps, and failure category. The single ledger document is named after the target collection (`mayoKnowledgeChunks_r2`).

Rules:

- Written and read only by the operator-run migration command. No API, Flutter, or RAG code path uses it.
- It has no user owner and contains no user health data.
- It stores a per-run owner token that acts as a run lock, not as a credential.
- Not part of normal deployment. See `DEPLOYMENT.md` and `mayoKnowledgeChunks` above.

# Glucose Intelligence Collections

Canonical, provider-independent glucose data. All Glucose Intelligence collections are backend-only: Flutter never
reads or writes them, and client security rules must deny every read and write (the backend uses the Admin SDK).
Records live in `glucose/` (domain) and `firebase/document/`, repositories in `firebase/repository/`. API behaviour:
`shared/api-contracts/glucose.md`, `glucose-meals.md`, `nightscout.md`.

| Collection | Document ID | Holds |
| --- | --- | --- |
| `glucoseReadings` | `{uid}_{PROVIDER}_{connectionId}_{yyyyMMddHH}` (6-hour UTC bucket start) | Canonical glucose readings of one source, each with its own key, provenance and quality flags |
| `glucoseTreatments` | same pattern | Canonical treatment events (carbohydrates, boluses) of one source |
| `glucoseSources` | `{uid}_{PROVIDER}_{connectionId}` | Per-collection checkpoint, coverage and last-run counts; no health values or credentials |

Rules:

- Every document carries `uid`; reads and writes are scoped to it and documents owned by another user are ignored.
- Reads fetch bucket documents by ID (`getAll`), at most 92 days per read. No composite index is needed.
- Bucket documents carry `recordKeyTokens` (`{uid}_{recordKey}` of active source-id records); moved-record lookups
  query it with `array-contains-any`, so its automatic single-field index must NOT be exempted.
- Recommended console setting: single-field index exemption for `records` on both bucket collections (cost only).
- Size: at most 1,000 records and 850,000 bytes of records per bucket; documents over 1,000,000 bytes are never written.
- TTL: none. No document is ever deleted by ingestion.
- Sources: `NIGHTSCOUT` (connection id `site-<hash of the site host>`) and `CARELINK_CSV` (connection id
  `d<24 hex>`, a per-user SHA-256 pseudonym of the pump serial, one per pump across all imports). CSV imports never
  move a checkpoint; their records keep the user-confirmed `originalTimeZone`.

## Meal intelligence collections

Only what the user said and decided is stored; glucose, carbohydrate and insulin values stay in the canonical
collections above and every response is computed on request.

| Collection | Document ID | Holds |
| --- | --- | --- |
| `glucoseMeals` | `{uid}_{mealId}` | A named meal of the user's library (unique active name) |
| `glucoseMealLogs` | `{uid}_{logId}` | One eaten occasion: time, optional carbohydrate amount and note, optional link to a recorded source event, context answer |
| `glucoseMealEvents` | `{uid}_{sha256(event key)}` | The user's decision on one recorded carbohydrate event (logged as a meal, not a meal, or skipped) |
| `glucoseMealPreferences` | `{uid}` | Whether suggestions and questions are shown |

Composite indexes (collection scope), required before `REPOCARE_GLUCOSE_MEALS_ENABLED=true`:

- `glucoseMealLogs`: `uid ASC, eatenAt DESC`
- `glucoseMealLogs`: `uid ASC, mealId ASC, eatenAt DESC`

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
