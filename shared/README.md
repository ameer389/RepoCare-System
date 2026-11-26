# RepoCare Shared Contracts

This folder contains cross-team contracts and specifications for RepoCare.

The `shared/` directory is the source of truth before implementation.

Backend, Flutter, AI, and Hardware teams must check this folder before writing code for any feature.

---

# Purpose

The purpose of this folder is to keep all teams aligned on:

- API endpoints
- Request and response DTOs
- Domain rules
- Feature boundaries
- Cross-team responsibilities
- Data ownership
- Safety rules
- Hardware and AI integration boundaries

No team should invent request bodies, response bodies, endpoint names, enum values, or feature rules without checking the related files here first.

---

# Folder Structure

```text
shared/
├── api-contracts/   # API endpoint contracts
├── domain/          # Domain designs and business boundaries
├── dto-specs/       # Request and response DTO specifications
├── constants/       # Shared constants notes or future shared values
└── README.md
```

---

# Development Rule

RepoCare follows Contract First Development.

This means:

```text
Contract first
Code second
```

Before implementing a feature:

1. Read the related domain file if it exists.
2. Read the related API contract.
3. Read all related DTO specs.
4. Confirm backend and Flutter are using the same request and response shape.
5. Then start coding.

---

# Feature Documentation Map

| Feature | Domain File | API Contract | DTO Folder |
|--------|-------------|--------------|------------|
| Authentication | Not required | `api-contracts/authentication.md` | `dto-specs/authentication/` |
| Profile | Not required | `api-contracts/profile.md` | `dto-specs/profile/` |
| Medical Reports | `domain/medical-reports.md` | `api-contracts/medical-reports.md` | `dto-specs/Medical-Reports/` |
| Health Summary | `domain/health-summary.md` | `api-contracts/health-summary.md` | `dto-specs/health-summary/` |
| Health Alerts | Not required | `api-contracts/alerts.md` | `dto-specs/Alerts/` |
| Notification Registration | Not required | `api-contracts/notifications.md` | Not required (`data: null`) |
| Meal Analysis | `domain/meal-notes.md` (meal notes table) | `api-contracts/meal-analysis.md` | `dto-specs/Meal-Analysis/` |
| Devices | Not required | `api-contracts/devices.md` | `dto-specs/Devices/` |
| Sensor Readings | `domain/sensor-readings.md` | `api-contracts/sensor-readings.md` | `dto-specs/Sensor-Readings/` |
| Hardware Ingestion | `domain/sensor-readings.md` | `api-contracts/hardware-ingestion.md` | `dto-specs/Hardware-Ingestion/` |
| AI Chat | `domain/ai-chat.md` | `api-contracts/ai-chat.md` | `dto-specs/AI-Chat/` |
| Report Insights | `domain/report-insights.md` | `api-contracts/report-insights.md` | `dto-specs/Report-Insights/` |
| Trends | `domain/trends.md` | `api-contracts/trends.md` | `dto-specs/Trends/` |

---

# Team Usage Guide

## Flutter Team

The Flutter team should mainly use:

```text
shared/api-contracts/
shared/dto-specs/
```

Flutter developers should check:

- Endpoint path
- HTTP method
- Required headers
- Request body
- Response body
- Error response
- Enum values
- Nullable fields
- Screen ownership rules

Flutter must not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Call AI providers directly.
- Run OCR locally.
- Extract biomarkers locally.
- Calculate health score locally.
- Generate health alerts locally.
- Normalize sensor readings as the source of truth.

Recommended Flutter usage:

```text
Screen -> State/Controller -> Repository -> Remote Datasource -> Backend API
```

---

## Backend Team

The Backend team should use all shared files.

Important folders:

```text
shared/api-contracts/
shared/dto-specs/
shared/domain/
```

Backend developers should check:

- Endpoint ownership
- Authentication requirements
- Validation rules
- DTO fields
- Status codes
- Firestore boundaries
- Storage boundaries
- Business rules
- Update behavior

Backend owns:

- REST APIs
- Firebase Admin SDK integration
- Firestore access
- Firebase Storage access
- Authentication verification
- Authorization rules
- OCR orchestration
- AI orchestration
- Health score calculation
- Health alert generation
- Sensor reading validation and normalization
- Hardware ingestion
- RAG context preparation

---

## AI Team

The AI team should mainly use:

```text
shared/domain/ai-chat.md
shared/api-contracts/ai-chat.md
shared/api-contracts/report-insights.md
shared/api-contracts/meal-analysis.md
shared/domain/medical-reports.md
shared/domain/health-summary.md
shared/dto-specs/AI-Chat/
shared/dto-specs/Report-Insights/
shared/dto-specs/Meal-Analysis/
```

The AI team owns:

- Retrieval strategy
- Prompting strategy
- Non-diagnostic response rules
- Use of computed Report Insight texts as chat context (Report Insights V1 is backend-owned and deterministic; the AI team does not generate insights)
- Meal analysis explanation concepts
- AI safety boundaries
- Context reference design

AI modules must not:

- Read raw Firestore documents directly.
- Receive Firebase service account credentials.
- Receive gateway tokens.
- Receive device secrets.
- Use raw extracted text freely in user-facing responses.
- Generate diagnosis.
- Prescribe treatment.
- Make emergency decisions.

AI must consume processed backend-approved context only.

Trends v1 is deterministic and does not use AI. `TrendSummary` is owned by the backend Trends feature and is separate from Report Insights.

---

## OCR / Report Processing Team

The OCR and report processing work should mainly use:

```text
shared/domain/medical-reports.md
shared/api-contracts/medical-reports.md
shared/api-contracts/report-insights.md
shared/dto-specs/Medical-Reports/
shared/dto-specs/Report-Insights/
```

This team owns:

- Document extraction
- OCR/native text cleaning
- Report type detection
- Biomarker extraction
- Unit normalization
- Reference range handling
- Biomarker flag classification
- Report processing status
- Report insight input preparation

OCR/report processing must not:

- Expose raw extracted text directly to Flutter.
- Expose Firebase Storage paths.
- Store biomarkers in unsupported structures.
- Mix report parsing logic inside Flutter.

---

## Hardware Team

The Hardware team should mainly use:

```text
shared/domain/sensor-readings.md
shared/api-contracts/devices.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/hardware-ingestion.md
shared/dto-specs/Devices/
shared/dto-specs/Sensor-Readings/
shared/dto-specs/Hardware-Ingestion/
```

The Hardware team owns:

- Sensor connection concepts
- RepoCare Band and BLE integration notes
- Optional Raspberry Pi / gateway integration
- Sensor payload format
- Sync batch behavior
- Offline buffering concepts
- Hardware reading metadata

Hardware must not:

- Write directly to Firestore.
- Receive Firebase service account credentials.
- Store gateway tokens in Flutter.
- Expose device secrets.
- Make medical decisions.
- Treat readings as clinical-grade monitoring.

The primary prototype path is RepoCare Band -> BLE -> Flutter -> authenticated backend API. Optional gateway hardware sends readings to its backend ingestion API only.

---

## QA / Testing Team

The QA team should use:

```text
shared/api-contracts/
shared/dto-specs/
docs/API_STRUCTURE.md
docs/FIREBASE_STRUCTURE.md
docs/ARCHITECTURE.md
```

QA should test:

- Correct endpoint path
- Correct HTTP method
- Authentication required
- Unauthorized access blocked
- User ownership enforced
- Required fields validation
- Invalid enum handling
- Empty state handling
- Error response format
- No direct Firestore access from Flutter
- No Firebase Storage paths in API responses
- No diagnosis or treatment wording in AI responses

---

# File Ownership Rules

## API Contracts

API contracts define:

- Endpoint path
- HTTP method
- Purpose
- Authentication
- Request body
- Response body
- Status codes
- Validation rules
- Security rules
- Update behavior

Backend and Flutter must follow them exactly.

---

## DTO Specs

DTO specs define:

- Field names
- Field types
- Required fields
- Nullable fields
- Enum values
- Example JSON
- Notes and restrictions

DTO specs are not code files.

Java DTOs and Dart models should be created later based on these specs.

---

## Domain Files

Domain files define:

- Feature purpose
- Business rules
- Safety rules
- Ownership boundaries
- Source data
- Forbidden behavior
- Relationship with other features

Domain files are used mainly for complex features.

---

# Contracted Endpoint Groups

These are contract namespaces, not a claim that every endpoint is implemented. Each feature contract records implementation status where needed.

```text
/auth
/profile
/reports
/health-summary
/alerts
/notifications
/meals
/devices
/sensor-readings
/hardware/readings
/ai-chat
/trends
```

---

# Current Firestore Collections

Official Firestore collections are:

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

`gateways` is reserved for optional/future gateway support. Trends has no collection in v1; it is computed from source data. FCM notification registrations are a bounded embedded list in `users/{uid}`, not a separate collection.

Rules:

- Use camelCase.
- Do not use snake_case.
- `mayoKnowledgeChunks` is system-owned shared Mayo knowledge for backend RAG retrieval, not user-owned health data.
- Do not expose Firestore documents directly through APIs.
- Flutter must never access Firestore directly.
- Hardware must never write directly to Firestore.
- AI must never consume raw Firestore documents directly.

---

# Safety Rules

RepoCare is informational only.

RepoCare must not:

- Diagnose diseases.
- Prescribe treatment.
- Recommend insulin dosing.
- Replace healthcare professionals.
- Make emergency decisions.
- Claim clinical-grade monitoring.
- Claim real-time emergency monitoring.

This applies to:

- AI Chat
- Report Insights
- Trends
- Alerts
- Meal Analysis
- Sensor Readings
- Health Summary

---

# Change Rules

Before changing any file inside `shared/`:

1. Identify the affected teams.
2. Update the related API contract.
3. Update the related DTO specs.
4. Update the related domain file if needed.
5. Update `docs/API_STRUCTURE.md` or `docs/FIREBASE_STRUCTURE.md` if global rules changed.
6. Inform Backend and Flutter before implementation changes.

Do not change endpoint names or DTO fields silently after coding starts.

---

# Implementation Readiness

A feature is ready for coding when it has:

```text
API Contract
DTO Specs
Domain Design if complex
Firebase structure if it stores data
Clear ownership rules
Clear safety rules
```

If a feature is missing these, do not implement it yet.

---

# Notes

- This folder is not a backend package.
- This folder is not a Flutter package.
- This folder contains documentation contracts only.
- Code models will be created later inside backend and mobile folders.
