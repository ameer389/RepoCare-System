# RepoCare Code Conventions

This document defines coding and organization conventions for the RepoCare system.

All teams must follow these conventions to keep the Flutter app, Spring Boot backend, AI modules, OCR modules, and hardware integrations clean, consistent, and maintainable.

---

# General Principles

RepoCare code should be:

- Simple
- Readable
- Modular
- Explicit
- Easy for the team to understand
- Easy to test later

Avoid:

- Over-engineering
- Hidden business logic
- Large files with unrelated responsibilities
- Copy-pasted validation rules
- Provider-specific AI assumptions inside shared contracts
- Direct access to infrastructure from the wrong layer

---

# Java Naming

Java is used in the Spring Boot backend.

Rules:

- Classes use `PascalCase`.
- Methods use `camelCase`.
- Fields use `camelCase`.
- Constants use `UPPER_SNAKE_CASE`.
- Packages use lowercase names under:

```text
com.repocare.backend
```

Examples:

```java
public class MedicalReportService {
    private static final int MAX_UPLOAD_SIZE_MB = 5;

    public MedicalReportResponse getMedicalReport(String reportId) {
        ...
    }
}
```

---

# Dart Naming

Dart is used in the Flutter mobile app.

Rules:

- Classes use `PascalCase`.
- Methods use `camelCase`.
- Variables use `camelCase`.
- Constants may use `lowerCamelCase` or `UPPER_SNAKE_CASE` depending on the project convention.
- File names use `snake_case`.
- Feature folders use lowercase names.

Examples:

```dart
class MedicalReportModel {
  final String reportId;
  final String reportName;

  MedicalReportModel({
    required this.reportId,
    required this.reportName,
  });
}
```

File example:

```text
medical_report_model.dart
```

---

# JSON Naming

All API JSON properties must use `camelCase`.

Correct:

```json
{
  "displayName": "Ahmed Ali",
  "createdAt": "2026-07-03T17:30:00Z",
  "reportType": "CBC"
}
```

Incorrect:

```json
{
  "display_name": "Ahmed Ali",
  "created_at": "2026-07-03T17:30:00Z"
}
```

---

# Firestore Naming

Firestore collection names must use `camelCase`.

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

Do not use snake_case collection names.

`mayoKnowledgeChunks` is a system-owned shared knowledge collection for backend Mayo RAG retrieval, not user-owned health data and not a public API contract.

Incorrect:

```text
medical_reports
health_alerts
sensor_readings
```

Correct:

```text
medicalReports
healthAlerts
sensorReadings
```

---

# Flutter Organization

Each Flutter feature should use a clear structure.

Recommended structure:

```text
features/
  feature_name/
    presentation/
      screens/
      widgets/
    state/
    repository/
    datasource/
    models/
    utils/
```

Example:

```text
features/
  medical_reports/
    presentation/
      screens/
        reports_screen.dart
        report_details_screen.dart
        upload_report_screen.dart
      widgets/
        report_card.dart
        biomarker_tile.dart
    state/
      medical_reports_controller.dart
      medical_reports_state.dart
    repository/
      medical_reports_repository.dart
    datasource/
      medical_reports_remote_datasource.dart
    models/
      medical_report_model.dart
      biomarker_model.dart
    utils/
      report_status_mapper.dart
```

---

# Recommended Flutter Feature Folders

Recommended Flutter feature folders:

```text
features/
  authentication/
  profile/
  medical_reports/
  report_insights/
  health_summary/
  alerts/
  meal_analysis/
  devices/
  sensor_readings/
  ai_chat/
  trends/
```

Optional gateway ingestion is not a Flutter feature. The primary RepoCare Band path uses Flutter BLE and authenticated Sensor Readings APIs.

---

# Flutter Rules

Flutter screens and widgets must stay thin.

Flutter owns:

- Screens
- Widgets
- Navigation
- UI state
- User interaction
- Loading states
- Empty states
- Error display
- Calling backend APIs
- Firebase Authentication client flow
- Firebase ID Token retrieval

Flutter must not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Call AI providers directly.
- Build AI prompts.
- Select raw RAG context.
- Parse medical reports.
- Run OCR.
- Extract biomarkers.
- Classify biomarkers.
- Calculate health scores.
- Generate health alerts.
- Generate report insights.
- Calculate trends as the source of truth.
- Normalize sensor readings as the source of truth.
- Contain backend business workflows.

Recommended Flutter flow:

```text
Screen
    ↓
State / Controller
    ↓
Repository
    ↓
Remote Datasource
    ↓
Backend API
```

---

# Flutter API Consumption Rules

Flutter API calls should go through repository or datasource layers.

Do not call APIs directly inside widgets.

Correct:

```text
Screen -> Controller -> Repository -> Remote Datasource -> API
```

Incorrect:

```text
Screen -> HTTP Client -> API
```

Flutter models should be created from:

```text
shared/dto-specs/
```

Flutter should not invent DTO fields that are not documented.

---

# Backend Organization

The Spring Boot backend owns business logic, validation, security, persistence, OCR, AI orchestration, health processing workflows, and hardware ingestion.

Recommended backend structure:

```text
backend/
  src/main/java/com/repocare/backend/
    auth/
    profile/
    report/
    insight/
    healthsummary/
    alert/
    meal/
    device/
    sensor/
    hardware/
    aichat/
    trend/
    ai/
    firebase/
    common/
```

---

# Backend Feature Package Structure

Each backend feature should follow a consistent structure when needed.

Example:

```text
reports/
  controller/
  service/
  repository/
  dto/
  model/
  mapper/
  validator/
```

Not every feature needs every folder from day one.

Start simple, but keep responsibilities separated.

---

# Backend Package Responsibilities

## auth

Owns:

- Firebase ID Token verification support
- Current user endpoint
- Complete registration workflow
- Authenticated user context

---

## profile

Owns:

- User profile APIs
- Health profile APIs
- Profile validation
- Profile persistence

---

## reports

Owns:

- Report upload
- Report list
- Report details
- Report retry
- Report delete
- Report processing orchestration

---

## insight

Owns:

- Report insight computation on read (deterministic, from the knowledge base resource; no persistence)
- Knowledge base loading (`resources/insights/biomarker-insights.json`)
- Non-diagnostic report explanation output

---

## healthsummary

Owns:

- Dashboard health summary generation
- Health score calculation
- Latest biomarkers summary
- Active alerts summary
- Connected devices summary
- Last sensor sync summary

---

## alert

Owns:

- Health alert generation
- Alert retrieval
- Mark alert as read
- Dismiss alert
- Alert source tracking

---

## meals

Owns:

- Meal image upload workflow
- Meal analysis workflow
- Meal analysis retrieval
- Meal analysis delete

---

## device

Owns:

- Device registration
- Device list
- Device details
- Device unlink/delete
- Device ownership validation
- Device status updates

---

## sensor

Owns:

- Latest sensor readings
- Historical sensor readings
- Flutter BLE reading submission when approved
- Reading validation
- Reading normalization
- Reading quality evaluation

---

## hardware

Owns:

- Gateway authentication
- Hardware ingestion endpoint
- Batch reading ingestion
- Gateway-to-user mapping
- Duplicate sync batch handling
- Hardware payload validation

---

## aichat

Owns:

- Chat sessions
- Chat messages
- AI Chat REST endpoints
- AI Chat service workflow
- Context reference storage
- AI Chat response handling

---

## trend

Owns:

- Trend aggregation
- Trend point generation
- Trend direction calculation
- Deterministic TrendSummary generation
- Trends API response

---

## ai

Owns:

- AI provider adapter
- RetrievalManager
- Prompt construction support
- AI response safety validation
- RAG context preparation

---

## ocr

Owns:

- OCR provider adapter
- Document extraction
- Extracted document normalization
- Report type detection support
- Parser strategy interfaces

---

## firebase

Owns:

- Firebase Admin initialization
- Firestore access helpers
- Firebase Storage access helpers
- Firebase user utilities

---

## common

Owns:

- Standard API response wrapper
- Common errors
- Common exceptions
- Shared validators
- Shared mappers
- Constants used across backend packages

---

# Controller Rules

Controllers should:

- Receive HTTP requests.
- Read authenticated user context.
- Validate request boundaries where appropriate.
- Call services.
- Return standard API responses.

Controllers should not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Run OCR.
- Extract biomarkers.
- Build AI prompts.
- Calculate health scores.
- Generate health alerts.
- Generate report insights.
- Calculate trends.
- Contain large workflow logic.

---

# Service Rules

Services own application workflows.

Examples:

- Report upload workflow.
- OCR processing workflow.
- Biomarker extraction workflow.
- Report insight computation (on read).
- Health summary generation workflow.
- Health alert generation workflow.
- Meal analysis workflow.
- Device registration workflow.
- Sensor reading normalization workflow.
- Hardware ingestion workflow.
- AI Chat workflow.
- Trends aggregation workflow.

Services may coordinate:

- Repositories
- Firebase Admin services
- Firebase Storage services
- OCR adapters
- AI adapters
- Hardware validators
- Validators
- Mappers

---

# Repository Rules

Repositories own persistence boundaries only.

Repositories should:

- Read from Firestore.
- Write to Firestore.
- Query user-owned data.
- Keep persistence logic isolated.
- Return internal models or persistence models.

Repositories should not:

- Contain business decisions.
- Build API responses.
- Generate AI prompts.
- Execute OCR.
- Calculate health scores.
- Generate health alerts.
- Generate report insights.
- Normalize sensor readings.
- Aggregate trends as business logic.

---

# DTO Rules

DTOs define public request and response shapes.

Rules:

- DTO fields use `camelCase`.
- DTOs must match files in `shared/dto-specs/`.
- DTOs must not expose Firestore document structures.
- DTOs must not expose Firebase Storage paths.
- DTOs must not expose raw extracted text unless explicitly approved for a backend-only endpoint.
- DTOs must not expose raw hardware packets.
- DTOs must not expose gateway tokens.
- DTOs must not expose device secrets.
- DTOs must not expose credentials or internal metadata.

DTOs must be documented in:

```text
shared/dto-specs/
```

before implementation.

---

# API Response Rules

All backend responses should follow the standard response wrapper:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Error response example:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "reportType",
      "message": "Unsupported report type."
    }
  ],
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Logging

The backend logs through SLF4J (Logback, provided by Spring Boot). This section is the single reference for backend logging. Do not add logging dependencies.

Declare a logger as:

```java
private static final Logger LOGGER = LoggerFactory.getLogger(MyClass.class);
```

Use `{}` placeholders, never string concatenation.

## Levels

| Level | Use for |
|-------|---------|
| `ERROR` | A request failed on our side (5xx) or an exception escaped unhandled. Include the stack trace. |
| `WARN` | An expected failure that someone may need to look at: a 4xx from `GlobalExceptionHandler`, an AI/embedding provider failure, an AI response rejected by the backend. One line, no stack trace. |
| `INFO` | One line per completed HTTP request, and important lifecycle events in existing feature logs. |
| `DEBUG` | Local diagnosis only. Enabled for `com.repocare.backend` by the `dev` profile. |

## What each layer logs

- **Request filter** (`RequestLoggingFilter`): one `INFO` line per request with method, path (no query string), status, and duration in ms. `/actuator/**` is not logged. An exception that escapes the request is logged once at `ERROR`, then rethrown unchanged; its request line shows `500` (the status the container's error dispatch sends), or the already-sent status if the response was committed before the exception. Tomcat's duplicate log for the same exception is switched off in `application.yml`.
- **`GlobalExceptionHandler`**: 5xx handlers log `ERROR` with the stack trace; 4xx handlers log one `WARN` line with the exception class name only (not the message, which can carry rejected input values).
- **AI providers** (`AnthropicAiProvider`, `GeminiEmbeddingProvider`): `WARN` on HTTP/transport failure (status, provider error type, attempt) and on rejected responses (stop reason, token counts).
- **AI Chat safety** (`AiChatSafetyPolicy`): `WARN` with the reason category when a generated response is rejected.
- Controllers, repositories, and mappers do not log. Do not add a log line to every method.

## Request ID

- Every request gets a `requestId` in the MDC. The log pattern prints it on every line of that request, together with `uid` once authenticated.
- An incoming `X-Request-Id` is reused only if it matches `[A-Za-z0-9-]{1,64}`; otherwise a UUID is generated.
- The value is returned in the `X-Request-Id` response header. Quote it when reporting a backend error.
- The MDC is cleared when the request ends. Background work (e.g. report processing) does not carry the `requestId`.

## Privacy (mandatory)

RepoCare handles health data. Never log:

- `Authorization` header, Firebase ID tokens, gateway tokens, API keys, or any credential
- User chat messages, AI responses, or prompts
- Biomarker values, report contents, `rawExtractedText`, or uploaded file contents
- Request or response bodies, and exception messages that may contain user input

Allowed: `requestId`, `uid`, `reportId`, `sessionId`, `alertId`, statuses, reason/error codes, exception class names, durations, token counts.

The rule in one sentence (confirmed 2026-11-25, `docs/FEATURE_REVIEW_2026-11.md`, MR-12/HA-6): opaque record ids (`reportId`, `alertId`, `sessionId`, `uid`, `requestId`) may appear in backend `WARN`/`INFO`/`ERROR` lines; names (people, files, reports), health values, report or file content, chat text and tokens never do. A failure is logged as a fixed category or an exception class name, never as the exception message.

AI Chat keeps its stricter rule (`shared/domain/ai-chat.md`): its log lines carry categories, enum names, rule ids and lengths only, never chat content, and do not add record ids beyond what the request MDC already prints.

When unsure whether a value is safe, log its identifier or category, not the value.

---

# Firebase Rules

Firebase is infrastructure only.

Rules:

- Firebase Admin SDK is used only in the backend.
- Flutter uses Firebase Authentication only.
- Flutter sends Firebase ID Tokens to backend APIs.
- Backend verifies Firebase ID Tokens.
- Backend accesses Firestore and Firebase Storage.
- Flutter never accesses Firestore directly.
- Flutter never accesses Firebase Storage directly.
- Hardware never writes directly to Firestore.
- AI modules never read raw Firestore documents directly.
- Firebase service account files must never be committed to GitHub.

---

# Firebase Storage Rules

Backend may store files in Firebase Storage.

Flutter must not upload directly to Firebase Storage.

Storage paths must not be exposed through public API responses.

Examples of storage-owned files:

```text
Medical report originals
Meal images
```

Storage paths are internal infrastructure details.

---

# OCR Rules

OCR logic belongs in the backend.

Rules:

- Use OCR providers through backend adapters.
- Do not put OCR logic inside Flutter.
- Do not expose raw extracted text directly to Flutter.
- Do not build one giant parser.
- Use report-specific parser strategies.

Examples:

```text
CbcReportParser
LftReportParser
KftReportParser
LipidProfileParser
BloodGlucoseParser
```

Each parser should focus on one report type.

---

# AI Rules

AI logic belongs in the backend.

Rules:

- AI provider must remain generic in contracts.
- Do not hardcode provider-specific assumptions in shared contracts.
- AI modules must consume processed context through `RetrievalManager`.
- AI modules must not read raw Firestore documents directly.
- AI modules must not receive Firebase Storage paths.
- AI modules must not receive gateway tokens.
- AI modules must not receive device secrets.
- AI modules must not receive Firebase service account credentials.
- AI responses must remain non-diagnostic.
- AI must not prescribe treatment.
- AI must not recommend insulin dosing.
- AI must not replace healthcare professionals.
- AI must not make emergency decisions.

---

# Hardware Rules

Hardware logic communicates with backend ingestion APIs only.

Rules:

- Hardware must not write directly to Firestore.
- Hardware must not receive Firebase service account credentials.
- Gateway tokens must not be stored in Flutter.
- Gateway tokens must not be committed to GitHub.
- Backend validates gateway identity before accepting readings.
- Backend maps gateway and device identifiers to the correct user.
- Sensor readings are informational only.
- Sensor readings must not be treated as clinical-grade monitoring.
- Sensor readings must not be used for emergency detection.
- Glucose readings must not be used for insulin decisions inside RepoCare.

---

# Trends Rules

Trends are generated by backend services.

Rules:

- Flutter displays trends only.
- Flutter must not calculate trends as the source of truth.
- Backend aggregates processed and validated source data.
- Backend calculates simple trend direction.
- Zero or one usable point omits a trend; two points return `UNKNOWN`; three or more may calculate multi-point direction.
- Trend points use `recordedDate: LocalDate` and Asia/Riyadh calendar days in v1.
- Trends has no AI dependency or Firestore collection in v1.
- Backend must not invent missing values.
- Trends are informational and non-diagnostic.

---

# Health Alerts Rules

Health alerts are generated by backend services.

Rules:

- Flutter may read alerts.
- Flutter may mark alerts as read.
- Flutter may dismiss alerts.
- Flutter must not create alerts.
- Alert severity is application-level priority, not clinical emergency severity.
- Health alerts are informational and non-diagnostic.

---

# File Rules

Do not commit:

- Firebase service account files
- `.env` files
- API keys
- Gateway tokens
- Device secrets
- Local IDE files
- Generated build outputs
- Temporary files
- Sensitive user data
- Test medical reports containing real personal data

Do not place:

- Firestore calls in Flutter UI classes
- Firebase Storage calls in Flutter UI classes
- Medical logic in Flutter widgets
- Business logic in backend controllers
- AI prompt logic in Flutter
- OCR logic in Flutter
- Direct Firebase access inside AI modules
- Hardware ingestion logic inside Flutter

---

# Architecture Protection Rules

Reject code changes that introduce:

- Business logic inside Flutter screens or widgets.
- Direct Flutter-to-Firestore access.
- Direct Flutter-to-Firebase Storage access.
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

# Shared Contract Rule

Before coding any feature, check:

```text
shared/api-contracts/
shared/dto-specs/
shared/domain/
```

Do not invent:

- Endpoint paths
- HTTP methods
- DTO fields
- Enum values
- Firestore collection names
- Storage path rules
- Safety behavior

without updating shared contracts first.

---

# Pull Request Review Rule

Before accepting a pull request, reviewers should check:

- Does the code follow the correct layer?
- Does Flutter only call APIs and Firebase Auth?
- Does backend own business logic?
- Are DTOs matching shared specs?
- Are endpoint paths matching shared contracts?
- Are forbidden secrets excluded?
- Are AI outputs non-diagnostic?
- Are sensor readings presented as informational only?
- Are Firestore collections named correctly?
- Are Firebase Storage paths hidden from public responses?

---

# Summary

RepoCare code must keep responsibilities clear:

- Flutter displays and calls APIs.
- Backend owns workflows, validation, Firebase access, and persistence.
- AI works through backend retrieval and provider boundaries.
- OCR works through backend adapters and parser strategies.
- Hardware sends readings through backend ingestion APIs.
- Trends, alerts, insights, health summaries, meals, and sensor outputs remain informational and non-diagnostic.
