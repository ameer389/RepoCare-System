# RepoCare Code Conventions

This document defines coding and organization conventions for the RepoCare system.

All teams must follow these conventions to keep the Flutter app, Spring Boot backend, AI modules, OCR modules, and hardware integrations clean and maintainable.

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

Rules:

- Screens and widgets must stay thin.
- Screens collect user actions and render UI only.
- Business logic must not be placed inside Flutter widgets.
- API calls should go through repository or datasource layers.
- Firebase Authentication may be used in Flutter only for login, registration, password reset, and obtaining the Firebase ID Token.
- Firestore must never be accessed directly from Flutter.
- Firebase Storage must never be accessed directly from Flutter.
- Flutter must not calculate health scores.
- Flutter must not extract biomarkers.
- Flutter must not run OCR.
- Flutter must not call AI providers directly.

---

# Backend Organization

The Spring Boot backend owns business logic, validation, security, persistence, OCR, AI orchestration, and health processing workflows.

Recommended structure:

```text
backend/
  src/main/java/com/repocare/backend/
    auth/
    profile/
    reports/
    healthsummary/
    meals/
    alerts/
    hardware/
    ai/
    ocr/
    firebase/
    common/
```

Feature package example:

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

Rules:

- Controllers expose REST endpoints and delegate immediately.
- Controllers must not contain business logic.
- Services own workflows and business rules.
- Repositories own persistence access.
- DTOs define request and response shapes.
- Mappers convert between Firestore/internal models and API DTOs.
- Validators handle feature-specific validation rules.
- Firebase, AI, OCR, and hardware packages must isolate external systems.
- OCR should be implemented as modular report-specific parser strategies.
- AI modules must consume processed context through retrieval boundaries, not raw Firebase documents.

---

# Controller Rules

Controllers should:

- Receive HTTP requests.
- Validate request boundaries where appropriate.
- Read authenticated user context.
- Call services.
- Return standard API responses.

Controllers should not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Run OCR.
- Extract biomarkers.
- Build AI prompts.
- Calculate health scores.
- Contain large workflow logic.

---

# Service Rules

Services own application workflows.

Examples:

- Report upload workflow.
- OCR processing workflow.
- Biomarker extraction workflow.
- Health summary generation workflow.
- Health alert generation workflow
- AI context building workflow.

Services may coordinate:

- Repositories
- Firebase Admin services
- OCR adapters
- AI adapters
- Hardware adapters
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

Repositories should not:

- Contain business decisions.
- Build API responses.
- Generate AI prompts.
- Execute OCR.
- Calculate health scores.

---

# Firebase Rules

Firebase is infrastructure only.

Rules:

- Firebase Admin SDK is used only in the backend.
- Flutter uses Firebase Authentication only.
- Flutter sends Firebase ID Tokens to backend APIs.
- Backend verifies Firebase ID Tokens.
- Backend accesses Firestore and Firebase Storage.
- Firebase service account files must never be committed to GitHub.

---

# OCR Rules

OCR logic belongs in the backend.

Rules:

- Use Google Vision OCR through a backend adapter.
- Do not put OCR logic inside Flutter.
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
- AI responses must remain non-diagnostic.
- AI must not prescribe treatment or replace healthcare professionals.

---

# DTO Rules

DTOs define public request and response shapes.

Rules:

- DTO fields use `camelCase`.
- DTOs must not expose Firestore document structures.
- DTOs must not expose Firebase Storage paths.
- DTOs must not expose raw OCR text unless explicitly approved for a backend-only endpoint.
- DTOs must not expose credentials or internal metadata.
- DTOs must be documented in `shared/dto-specs/` before implementation.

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

# File Rules

Do not commit:

- Firebase service account files
- `.env` files
- API keys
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

---

# Architecture Protection Rules

Reject code changes that introduce:

- Business logic inside Flutter screens or widgets.
- Direct Flutter-to-Firestore access.
- Direct Flutter-to-Firebase Storage access.
- AI logic inside Flutter.
- OCR or biomarker extraction logic inside Flutter.
- Backend business rules inside controllers.
- Circular dependencies between features.
- Direct Firebase access from AI modules.
- One large God service that owns unrelated workflows.

---

# General Style

Use code that is:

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