# RepoCare Backend

Spring Boot backend foundation for RepoCare, the AI-Powered Health Insight Platform.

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

Auth/Profile Firestore persistence exists, and thin authenticated read APIs currently read health data from Firestore through backend repositories.

Clients must not directly access Cloud Firestore or Firebase Storage. Firebase Storage feature integration remains deferred until its actual feature workflow is implemented.
