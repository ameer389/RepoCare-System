# RepoCare API Structure

This document defines the global standards that every backend API in RepoCare must follow.

All teams including Backend, Flutter, AI, and Hardware must follow these conventions to keep the system consistent.

---

# Base URL

All backend APIs use the following base path:

```text
/api/v1
```

Examples:

```text
/api/v1/auth/me
/api/v1/reports
/api/v1/reports/{reportId}/insight
/api/v1/profile
/api/v1/health-summary
/api/v1/alerts
/api/v1/notifications/registration
/api/v1/meals/analyze
/api/v1/devices
/api/v1/sensor-readings/latest
/api/v1/hardware/readings
/api/v1/ai-chat
/api/v1/trends
```

---

# Endpoint Groups

| Endpoint | Purpose |
|----------|---------|
| `/auth` | Authentication status and registration completion |
| `/profile` | User profile and health profile |
| `/reports` | Medical report upload, management, and report insights |
| `/health-summary` | Dashboard health summary |
| `/alerts` | Backend-generated health alerts and notification-like messages |
| `/notifications` | Authenticated mobile installation registration for FCM delivery |
| `/meals` | Meal image analysis and nutrition summaries |
| `/devices` | Connected devices and external data sources |
| `/sensor-readings` | User-facing sensor reading retrieval and Flutter BLE submissions |
| `/hardware/readings` | Optional/future Raspberry Pi or gateway ingestion |
| `/ai-chat` | AI assistant conversations |
| `/trends` | Health trends and summaries |

---

# HTTP Methods

| Method | Purpose |
|---------|---------|
| GET | Retrieve resources |
| POST | Create resources or trigger actions |
| PUT | Replace an existing resource |
| PATCH | Partially update a resource |
| DELETE | Remove a resource |

---

# Standard Response Format

Every successful API response should follow this structure:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Every error response should follow this structure:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "email",
      "message": "Email is required."
    }
  ],
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Every response outside `/actuator/**` carries an `X-Request-Id` header that identifies the request in backend logs. Clients may send their own `X-Request-Id` (`[A-Za-z0-9-]{1,64}`); otherwise the backend generates one. See the Logging section in `docs/CODE_CONVENTIONS.md`.

---

# HTTP Status Codes

| Code | Meaning |
|------|---------|
| 200 | Success |
| 201 | Resource created |
| 202 | Accepted for processing or ingestion |
| 204 | Success with no content |
| 400 | Bad request |
| 401 | Unauthorized |
| 403 | Forbidden |
| 404 | Resource not found |
| 409 | Conflict |
| 413 | Payload too large |
| 415 | Unsupported media type |
| 422 | Validation failed |
| 500 | Unexpected server error. |
| 503 | Service temporarily unavailable (sent with Retry-After) |

---

# Naming Conventions

## API Endpoints

Rules:

- Use lowercase.
- Use nouns instead of verbs.
- Use plural resource names whenever appropriate.
- Use RESTful naming conventions.
- Use kebab-case only when the endpoint name contains multiple words.

Examples:

```text
/reports
/alerts
/meals
/devices
/sensor-readings
/health-summary
/ai-chat
```

Do not use uppercase endpoint names.

Correct:

```text
/alerts
```

Incorrect:

```text
/Alerts
```

---

## JSON Properties

All JSON properties must use **camelCase**.

Example:

```json
{
  "displayName": "Ahmed Ali",
  "createdAt": "2026-07-03T17:30:00Z",
  "reportType": "CBC"
}
```

---

## Firestore

Firestore collection names must use **camelCase**.

Official collection names:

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
providerConnections        (Google Health; backend-only)
providerAccountLinks       (Google Health; backend-only)
oauthStates                (Google Health; backend-only, short-lived)
healthSamples              (Google Health; backend-only)
healthDailyMetrics         (Google Health; backend-only)
healthSessions             (Google Health; backend-only)
mayoCorpusMigrationBuilds  (operator tool output only; not app data)
```

Rules:

- Use camelCase for collection names.
- Do not use snake_case collection names.
- `mayoKnowledgeChunks` is a system-owned shared knowledge collection for backend Mayo RAG retrieval, not user-owned health data and not a public API contract.
- Do not expose Firestore document structures through public APIs.
- Firestore access must go through the Spring Boot backend only.
- Flutter must never access Firestore directly.
- Flutter must never access Firebase Storage directly.
- Hardware must never write directly to Firestore.
- AI modules must never read raw Firestore documents directly.

---

# Authentication

Most protected user-facing endpoints require:

```text
Authorization: Bearer <Firebase ID Token>
```

Authentication is handled using Firebase Authentication.

Flutter authenticates users directly with Firebase Authentication, receives a Firebase ID Token, and sends it to the Spring Boot backend with every protected user-facing request.

The backend verifies the Firebase ID Token using Firebase Admin SDK before executing authorization rules or business logic.

Flutter must never access Firestore or Firebase Storage directly.

---

# Hardware Authentication

Hardware ingestion endpoints do not use Firebase user authentication.

Raspberry Pi, gateway devices, or trusted hardware bridges must use backend-controlled gateway authentication.

Recommended header:

```text
X-Gateway-Token: <Gateway Token>
```

Example hardware endpoint:

```text
POST /api/v1/hardware/readings
```

Rules:

- Gateway tokens are issued and managed by the backend.
- Gateway tokens must never be stored in Flutter.
- Gateway tokens must never be committed to GitHub.
- Hardware must never receive Firebase service account credentials.
- Hardware must communicate only through backend ingestion APIs.
- Backend maps gateway and device identifiers to the correct user.

---

# API Versioning

All endpoints must include the API version.

Current version:

```text
/api/v1
```

Future versions must remain backward compatible whenever possible.

---

# Feature Endpoint Summary

Labels describe repository state on `main`; they do not turn future contracts into live endpoints.

## Authentication

`IMPLEMENTED`

```text
GET /api/v1/auth/me
POST /api/v1/auth/complete-registration
```

## Profile

`IMPLEMENTED`

```text
GET /api/v1/profile
PUT /api/v1/profile
```

`GET /api/v1/profile/summary` is `FUTURE / NOT IMPLEMENTED` and has no approved DTO.

## Medical Reports

`IMPLEMENTED / LOCKED`

```text
POST /api/v1/reports
GET /api/v1/reports
GET /api/v1/reports/{reportId}
GET /api/v1/reports/{reportId}/file
POST /api/v1/reports/{reportId}/retry
DELETE /api/v1/reports/{reportId}
```

## Report Insights

`V1 IMPLEMENTED` (2026-10-17): deterministic compute on read from the `COMPLETED` report and the backend knowledge base, bilingual via `Accept-Language`, no `riskLevel`, nothing stored. Rules: `shared/domain/report-insights.md`.

```text
GET /api/v1/reports/{reportId}/insight
```

## Health Summary

`IMPLEMENTED` with compute on read: each GET recomputes the summary (Heart Health Score V1 with `scoreBasis`, Overall Status with `attentionItems`, comparator-preserving highlights, active alerts, non-synthetic empty state, versioned score history), persists it, and returns it; on failure it returns the last persisted snapshot or the empty state. Rules: `shared/domain/health-summary.md`.

```text
GET /api/v1/health-summary
```

## Health Alerts

`GET`, `PATCH` status lifecycle, generic persisted creation/deduplication, Medical Report generation/reconciliation, and MEDIUM/HIGH best-effort backend FCM delivery are `IMPLEMENTED`. LOW remains in-app only. Only definitive FCM `UNREGISTERED` triggers conditional invalid-token cleanup; ambiguous failures retain registrations. Future source triggers, Flutter notification-client integration, and Flutter Alerts UI remain later work. Health Summary reads active alerts on each computation, so no cache synchronization is needed.

```text
GET /api/v1/alerts
PATCH /api/v1/alerts/{alertId}/status
```

## Notification Registration

`IMPLEMENTED` for authenticated PUT/DELETE, embedded persistence, and backend delivery use of current registrations. Flutter notification-client integration remains later work.

```text
PUT /api/v1/notifications/registration
DELETE /api/v1/notifications/registration/{installationId}
```

The authenticated UID is never supplied by Flutter. Registrations are embedded in `users/{uid}` rather than stored in a new collection. See `shared/api-contracts/notifications.md`.

## Meal Analysis

The analysis endpoint accepts one JPEG, PNG, or WebP image up to 5 MiB. The image is decoded on the server (an unreadable image is `400`) and a downscaled JPEG copy is sent for analysis. Each user may start at most 20 analyses per rolling hour and 50 per rolling day; over the limit returns `429` with `Retry-After`. Each detected food has a `category` from a fixed list and `confidence: null`. `mealNotes` link the meal's food categories to the user's newest flagged report results, from the approved table `shared/domain/meal-notes.md`, decided at analysis time and rendered in the request's `Accept-Language` on every endpoint. Each note has a `kind`, `LIMIT` or `POSITIVE`. Only report results inside the 24-month evidence window are used. `riskLevel` is `ATTENTION` (at least one `LIMIT` note; UI label "انتباه" / "Attention", never "خطر" / "Risk"), `NO_ATTENTION` (no `LIMIT` note; `POSITIVE` notes may still be shown), or `UNKNOWN` (failed, or notes not evaluated). Completed analyses return `201`. Failed analyses are stored and return `422` with the result in `data`. See `shared/api-contracts/meal-analysis.md`.

```text
POST /api/v1/meals/analyze
GET /api/v1/meals
GET /api/v1/meals/{mealId}
DELETE /api/v1/meals/{mealId}
```

## Devices

`GET ENDPOINTS IMPLEMENTED`; `POST /register` `IMPLEMENTED`; unlink is contracted/not yet implemented.

```text
GET /api/v1/devices
GET /api/v1/devices/{deviceId}
POST /api/v1/devices/register
DELETE /api/v1/devices/{deviceId}
```

## Sensor Readings

`GET ENDPOINTS IMPLEMENTED`; `POST` `IMPLEMENTED`; processed daily aggregation `IMPLEMENTED` as a compute-on-read source for Trends (no endpoint).

```text
GET /api/v1/sensor-readings/latest
GET /api/v1/sensor-readings
POST /api/v1/sensor-readings
```

## Hardware Ingestion

`FUTURE / OPTIONAL / NOT IMPLEMENTED`

```text
POST /api/v1/hardware/readings
```

## AI Chat

`ACTIVE AI FEATURE BRANCH / NOT ON MAIN`; coordinate with the AI team.

```text
GET /api/v1/ai-chat/sessions
POST /api/v1/ai-chat/sessions
GET /api/v1/ai-chat/sessions/{sessionId}
POST /api/v1/ai-chat/sessions/{sessionId}/messages
DELETE /api/v1/ai-chat/sessions/{sessionId}
```

## Trends

`BIOMARKER V1 IMPLEMENTED`; `SENSOR IMPLEMENTED` (compute-on-read daily averages of `VALID` readings); `healthScoreTrend` is null until Trends reads the Health Summary score history.

```text
GET /api/v1/trends
```

Trends endpoint details are defined in:

```text
shared/api-contracts/trends.md
```

---

# General Rules

- Never expose Firestore document structures directly.
- Never expose Firebase Storage paths directly.
- Never expose gateway tokens, device secrets, API keys, or credentials.
- Always communicate using DTOs.
- Keep request and response models explicit.
- Business logic belongs only in the backend.
- Flutter communicates with the system through REST APIs.
- Flutter may use Firebase Authentication only for user authentication and token retrieval.
- Flutter must never calculate health scores.
- Flutter must never generate health alerts.
- Flutter must never run OCR.
- Flutter must never call AI providers directly.
- Flutter must never normalize sensor readings as the source of truth.
- Flutter must never generate report insights.
- Hardware communicates through documented ingestion APIs only.
- AI modules consume processed context through backend retrieval boundaries.
- AI and Hardware integrations must use documented API contracts.
- API contracts in `shared/` are the source of truth before implementation.
