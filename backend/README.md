# RepoCare Backend

Spring Boot backend for RepoCare, the AI-Powered Health Insight Platform.

This module owns the server-side boundary for authorization, business workflows, persistence, report processing, OCR, AI orchestration, health summaries, alerts, and sensor normalization.

## Stack

- Java 17
- Spring Boot 3.5.16
- Maven with Maven Wrapper
- Packaging: jar

## Commands

Run tests:

```powershell
.\mvnw.cmd test
```

Compile:

```powershell
.\mvnw.cmd compile
```

Run locally:

```powershell
.\mvnw.cmd spring-boot:run
```

Run with the development profile:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Health check:

```text
GET /actuator/health
```

## Current Scope

Firebase Admin SDK is integrated for Firebase ID Token verification. Credentials are loaded from Google Application Default Credentials through `GOOGLE_APPLICATION_CREDENTIALS`; the service-account JSON file must remain outside the repository.

Flutter clients use Firebase Authentication, retrieve a Firebase ID Token, and send it to Spring Boot with:

```text
Authorization: Bearer <Firebase ID Token>
```

Spring Boot verifies the token and uses the Firebase UID as the canonical authenticated user ID. `401 Unauthorized` and `403 Forbidden` responses use the standard RepoCare API envelope.

Revoked-token checking is intentionally deferred; this phase uses Firebase Admin `verifyIdToken(idToken)`.

Every feature reads and writes Firestore and Firebase Storage only through backend repositories; see `docs/API_STRUCTURE.md` for the implementation status of each endpoint group.

Clients must not directly access Cloud Firestore or Firebase Storage.

## Medical Reports OCR

Medical Reports use native PDF text extraction first. When OCR is required, the current production OCR adapter is Google Document AI behind the replaceable `OcrProvider` boundary.

For the current RepoCare Render deployment, configure these runtime environment variables:

```text
FIREBASE_STORAGE_BUCKET=repocare-dev.firebasestorage.app
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_ENABLED=true
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROJECT_ID=repocare-dev
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_LOCATION=eu
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROCESSOR_ID=c67336aa0d48cff5
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROCESSOR_VERSION=pretrained-ocr-v2.1-2024-08-07
```

Optional, with its default:

```text
REPOCARE_MEDICAL_REPORT_BUSY_RETRY_AFTER=30s
```

When the medical-report processing queue is full, upload and retry return `503 Service Unavailable` with a `Retry-After` header carrying this delay in whole seconds. A rejected upload is rolled back; a rejected retry leaves the report `FAILED`.

The Document AI client uses Google Application Default Credentials (ADC). Reuse the same ADC-backed backend/Firebase service account and grant it the Document AI API User role; do not configure a second Document AI credential system. Any service-account JSON or other credential material must remain outside the repository and be supplied through the deployment platform's secret mechanism. The processor version is pinned through the configured processor-version resource, and regional routing is derived from the configured location, for example `eu-documentai.googleapis.com:443` for EU processors.
